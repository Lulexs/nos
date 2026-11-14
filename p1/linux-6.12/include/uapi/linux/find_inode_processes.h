#ifndef _UAPI_LINUX_FIND_INODE_PROCESSES_H
#define _UAPI_LINUX_FIND_INODE_PROCESSES_H

#include <linux/types.h>

struct process_info {
    __s32 pid;
    __s32 priority;
    __s32 nice;
    __u32 uid;

    __u64 memory_bytes;
    __u64 cpu_time_ns;
};

#endif
