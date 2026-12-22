// QEMU user mode has no Android ashmem driver. Use Linux ARM64 memfd_create.
#include <stddef.h>
extern long syscall(long, ...);
extern int ftruncate(int, long);
extern int dprintf(int, const char *, ...);
int ashmem_create_region(const char *name, size_t size) {
  int fd = syscall(279, "probe", 1);
  dprintf(2, "shared memory fd=%d size=%lu\n", fd, size);
  if (fd < 0 || ftruncate(fd, size))
    return -1;
  return fd;
}
