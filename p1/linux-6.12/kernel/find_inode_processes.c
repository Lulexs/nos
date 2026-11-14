#include <linux/find_inode_processes.h>
#include <linux/kernel.h>
#include <linux/syscalls.h>

#include <linux/err.h>
#include <linux/fs.h>
#include <linux/limits.h>
#include <linux/namei.h>
#include <linux/slab.h>
#include <linux/string.h>

#include <linux/cred.h>
#include <linux/fdtable.h>
#include <linux/mm.h>
#include <linux/rcupdate.h>
#include <linux/sched.h>
#include <linux/sched/cputime.h>
#include <linux/sched/signal.h>
#include <linux/uaccess.h>
#include <linux/uidgid.h>
#include <linux/user_namespace.h>
#include <linux/vmalloc.h>

#define MAX_PROCESS_ENTRIES 4096

struct inode_search_context {
  struct inode *target_inode;
};

// data - fourth parameter in iterate_fd call
// file - pointer to file descriptor
static int match_inode_callback(const void *data, struct file *file,
                                unsigned int fd) {
  const struct inode_search_context *ctx = data;
  (void)fd;
  return file_inode(file) == ctx->target_inode;
}

static bool process_has_inode(struct task_struct *task,
                              struct inode *target_inode) {
  struct files_struct *files;
  struct inode_search_context ctx = {.target_inode = target_inode};
  bool found = false;

  task_lock(task);

  files = task->files;
  if (files) {
    found = iterate_fd(files, 0, match_inode_callback, &ctx) != 0;
  }

  task_unlock(task);

  return found;
}

static void collect_process_info(struct task_struct *task,
                                 struct process_info *info) {
  struct mm_struct *mm;
  u64 utime = 0;
  u64 stime = 0;

  info->pid = task_tgid_vnr(task);
  info->priority = READ_ONCE(task->prio);
  info->nice = task_nice(task);
  info->uid = from_kuid_munged(current_user_ns(), task_uid(task));
  info->memory_bytes = 0;

  task_lock(task);

  mm = task->mm;
  if (mm)
    info->memory_bytes = (u64)get_mm_rss(mm) << PAGE_SHIFT;

  task_unlock(task);

  thread_group_cputime_adjusted(task, &utime, &stime);
  info->cpu_time_ns = utime + stime;
}

SYSCALL_DEFINE3(find_inode_processes, const char __user *, path,
                struct process_info __user *, buffer, size_t, max_entries) {
  char *kernel_path;
  struct path resolved_path;
  struct inode *target_inode;
  struct process_info *results = NULL;
  struct task_struct *task;

  size_t count = 0;
  bool overflow = false;
  long ret;

  if (max_entries > MAX_PROCESS_ENTRIES)
    return -E2BIG;
  if (max_entries > 0 && !buffer)
    return -EINVAL;

  // strndup_user is safe in case userspace path is not null-terminated
  // When there isn't null-terminal within PATH_MAX it returns an error
  // Will read past userspace string boundary if not null-terminated until null
  // terminal is found
  kernel_path = strndup_user(path, PATH_MAX);

  if (IS_ERR(kernel_path))
    return PTR_ERR(kernel_path);
  if (kernel_path[0] != '/') {
    ret = -EINVAL;
    goto out_free_path;
  }

  ret = kern_path(kernel_path, LOOKUP_FOLLOW, &resolved_path);
  if (ret)
    goto out_free_path;

  target_inode = d_inode(resolved_path.dentry);
  if (!target_inode) {
    ret = -ENOENT;
    goto out_put_path;
  }

  if (max_entries > 0) {
    // allocates memory that is virtually contiguous (not necessarily physically
    // contiguous)
    results = kvcalloc(max_entries, sizeof(*results), GFP_KERNEL);
    if (!results) {
      ret = -ENOMEM;
      goto out_put_path;
    }
  }

  // protects task_struct objects, but not their fields or processes from
  // changing
  rcu_read_lock();

  for_each_process(task) {
    if (!process_has_inode(task, target_inode))
      continue;
    if (count >= max_entries) {
      overflow = true;
      break;
    }

    collect_process_info(task, &results[count]);
    count++;
  }

  rcu_read_unlock();

  if (overflow) {
    ret = -ENOSPC;
    goto out_free_results;
  }

  if (count > 0) {
    if (copy_to_user(buffer, results, count * sizeof(*results))) {
      ret = -EFAULT;
      goto out_free_results;
    }
  }

  ret = (long)count;

out_free_results:
  kvfree(results);

out_put_path:
  path_put(&resolved_path);

out_free_path:
  kfree(kernel_path);

  return ret;
}
