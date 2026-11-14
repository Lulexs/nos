#include <linux/init.h>
#include <linux/kernel.h>
#include <linux/module.h>

#include <linux/proc_fs.h>
#include <linux/seq_file.h>
#include <linux/uaccess.h>

#include <linux/limits.h>
#include <linux/mutex.h>
#include <linux/slab.h>
#include <linux/string.h>

#include <linux/dcache.h>
#include <linux/fdtable.h>
#include <linux/fs.h>
#include <linux/namei.h>

#include <linux/cred.h>
#include <linux/math64.h>
#include <linux/mm.h>
#include <linux/rcupdate.h>
#include <linux/sched.h>
#include <linux/sched/mm.h>
#include <linux/sched/signal.h>
#include <linux/uidgid.h>

#define PROC_NAME "find_inode_processes"
#define MAX_TASKS 4096

static char target_path[PATH_MAX];
static DEFINE_MUTEX(path_mutex);

struct process_info {
  pid_t pid;
  int priority;
  int nice;
  unsigned int uid;
  u64 memory_bytes;
  u64 cpu_time_ns;
};

static int match_inode_callback(const void *data, struct file *file,
                                unsigned int fd) {
  const struct inode *target_inode = data;
  (void)fd;
  return file_inode(file) == target_inode;
}

static bool process_has_inode(struct task_struct *task,
                              struct inode *target_inode) {
  struct files_struct *files;
  bool found = false;

  task_lock(task);

  files = task->files;
  if (files)
    found = iterate_fd(files, 0, match_inode_callback, target_inode) != 0;

  task_unlock(task);

  return found;
}

static u64 process_cpu_time(struct task_struct *task) {
  struct task_struct *thread;
  u64 total = 0;

  rcu_read_lock();

  if (task->signal) {
    total = READ_ONCE(task->signal->sum_sched_runtime);
    for_each_thread(task, thread) total +=
        READ_ONCE(thread->se.sum_exec_runtime);
  }

  rcu_read_unlock();

  return total;
}

static void collect_process_info(struct task_struct *task,
                                 struct process_info *info) {
  struct mm_struct *mm;

  info->pid = task_tgid_vnr(task);
  info->priority = READ_ONCE(task->prio);
  info->nice = task_nice(task);
  info->uid = __kuid_val(task_uid(task));

  info->memory_bytes = 0;

  mm = get_task_mm(task);

  if (mm) {
    info->memory_bytes = (u64)get_mm_rss(mm) * PAGE_SIZE;

    mmput(mm);
  }

  info->cpu_time_ns = process_cpu_time(task);
}

static int find_inode_show(struct seq_file *m, void *v) {
  struct path resolved_path;
  struct inode *target_inode;

  struct task_struct *task;
  struct task_struct **tasks;
  struct process_info *results;

  char *path;

  size_t task_count = 0;
  size_t match_count = 0;
  size_t i;

  bool truncated = false;
  int ret;

  (void)v;

  path = kmalloc(PATH_MAX, GFP_KERNEL);
  if (!path)
    return -ENOMEM;

  tasks = kvcalloc(MAX_TASKS, sizeof(*tasks), GFP_KERNEL);
  if (!tasks) {
    kfree(path);
    return -ENOMEM;
  }

  results = kvcalloc(MAX_TASKS, sizeof(*results), GFP_KERNEL);
  if (!results) {
    kvfree(tasks);
    kfree(path);
    return -ENOMEM;
  }

  mutex_lock(&path_mutex);
  strscpy(path, target_path, PATH_MAX);
  mutex_unlock(&path_mutex);

  if (path[0] == '\0') {
    seq_puts(m, "No target file specified.\n");
    goto cleanup;
  }

  ret = kern_path(path, LOOKUP_FOLLOW, &resolved_path);

  if (ret) {
    seq_printf(m, "Cannot resolve path: %s (error %d)\n", path, ret);
    goto cleanup;
  }

  target_inode = d_inode(resolved_path.dentry);

  if (!target_inode) {
    seq_puts(m, "Target inode not found.\n");
    goto release_path;
  }

  rcu_read_lock();

  for_each_process(task) {
    if (task_count >= MAX_TASKS) {
      truncated = true;
      break;
    }

    get_task_struct(task);
    tasks[task_count++] = task;
  }

  rcu_read_unlock();

  for (i = 0; i < task_count; i++) {
    task = tasks[i];

    if (process_has_inode(task, target_inode)) {
      collect_process_info(task, &results[match_count]);

      match_count++;
    }

    put_task_struct(task);
  }

  seq_printf(m, "File: %s\n", path);
  seq_printf(m, "Matching processes: %zu\n\n", match_count);

  seq_printf(m, "%-8s %-8s %-10s %-8s %-15s %-15s\n", "PID", "UID", "PRIORITY",
             "NICE", "RSS (KiB)", "CPU (seconds)");

  for (i = 0; i < match_count; i++) {
    struct process_info *info = &results[i];
    u32 remainder;
    u64 seconds;

    seconds = div_u64_rem(info->cpu_time_ns, NSEC_PER_SEC, &remainder);

    seq_printf(m, "%-8d %-8u %-10d %-8d %-15llu %llu.%03u\n", info->pid,
               info->uid, info->priority, info->nice,
               (unsigned long long)(info->memory_bytes / 1024),
               (unsigned long long)seconds, remainder / NSEC_PER_MSEC);
  }

  if (truncated)
    seq_printf(m, "\nWarning: task scan limited to %d processes.\n", MAX_TASKS);

release_path:
  path_put(&resolved_path);

cleanup:
  kvfree(results);
  kvfree(tasks);
  kfree(path);

  return 0;
}

static int find_inode_open(struct inode *inode, struct file *file) {
  (void)inode;

  return single_open(file, find_inode_show, NULL);
}

static ssize_t find_inode_write(struct file *file, const char __user *buffer,
                                size_t count, loff_t *ppos) {
  char *input;
  char *path;

  (void)file;

  if (*ppos != 0)
    return -EINVAL;

  if (count == 0 || count >= PATH_MAX)
    return -EINVAL;

  input = kmalloc(count + 1, GFP_KERNEL);
  if (!input)
    return -ENOMEM;

  if (copy_from_user(input, buffer, count)) {
    kfree(input);
    return -EFAULT;
  }

  if (memchr(input, '\0', count)) {
    kfree(input);
    return -EINVAL;
  }

  input[count] = '\0';
  path = strim(input);

  if (path[0] != '/') {
    kfree(input);
    return -EINVAL;
  }

  mutex_lock(&path_mutex);
  strscpy(target_path, path, sizeof(target_path));
  mutex_unlock(&path_mutex);

  kfree(input);

  *ppos += count;

  return count;
}

static const struct proc_ops find_inode_ops = {
    .proc_open = find_inode_open,
    .proc_read = seq_read,
    .proc_write = find_inode_write,
    .proc_lseek = seq_lseek,
    .proc_release = single_release,
};

static int __init find_inode_init(void) {
  if (!proc_create(PROC_NAME, 0644, NULL, &find_inode_ops))
    return -ENOMEM;

  pr_info("find_inode_module: loaded\n");

  return 0;
}

static void __exit find_inode_exit(void) {
  remove_proc_entry(PROC_NAME, NULL);

  pr_info("find_inode_module: unloaded\n");
}

module_init(find_inode_init);
module_exit(find_inode_exit);

MODULE_LICENSE("GPL");
MODULE_AUTHOR("Luka");
MODULE_DESCRIPTION("Find processes with open FDs referencing an inode");
