#include <errno.h>
#include <inttypes.h>
#include <pwd.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/syscall.h>
#include <unistd.h>

#include "../linux-6.12/include/uapi/linux/find_inode_processes.h"

#define __NR_find_inode_processes 463
#define MAX_RESULTS 1024

int main(int argc, char *argv[]) {
  struct process_info *processes;
  const char *path;
  long count;
  long i;

  if (argc != 2) {
    fprintf(stderr, "Usage: %s <absolute_path>\n", argv[0]);
    return 1;
  }

  path = argv[1];

  processes = calloc(MAX_RESULTS, sizeof(*processes));

  if (!processes) {
    perror("calloc");
    return 1;
  }

  count = syscall(__NR_find_inode_processes, path, processes, MAX_RESULTS);

  if (count == -1) {
    fprintf(stderr, "Syscall failed: %s\n", strerror(errno));

    free(processes);
    return 1;
  }

  printf("File: %s\n", path);
  printf("Matching processes: %ld\n\n", count);

  printf("%-8s %-12s %-10s %-8s %-15s %-15s\n", "PID", "USERNAME", "PRIORITY",
         "NICE", "RSS (KiB)", "CPU (seconds)");

  for (i = 0; i < count; i++) {
    struct process_info *p = &processes[i];
    struct passwd *pw = getpwuid(p->uid);

    char uid_string[32];
    const char *username;

    if (pw) {
      username = pw->pw_name;
    } else {
      snprintf(uid_string, sizeof(uid_string), "%u", p->uid);
      username = uid_string;
    }

    printf("%-8d %-12s %-10d %-8d %-15" PRIu64 " %-15.3f\n", p->pid, username,
           p->priority, p->nice, (uint64_t)(p->memory_bytes / 1024),
           (double)p->cpu_time_ns / 1000000000.0);
  }

  free(processes);

  return 0;
}
