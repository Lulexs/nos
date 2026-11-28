obj-m += find_inode_module.o

KDIR := $(HOME)/kernel-project/linux-6.12

all:
	$(MAKE) -C $(KDIR) M=$(CURDIR) modules

clean:
	$(MAKE) -C $(KDIR) M=$(CURDIR) clean
