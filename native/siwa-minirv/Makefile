# SIWA MiniRV
#
# Stage 20.15-F
#
# Native functional/architectural execution backend with explicit
# local-memory, CSR, timer, peripheral and native-protocol policies.

SHELL := /bin/sh

CC ?= cc

VERSION_FILE := VERSION
UPSTREAM_COMMIT_FILE := third_party/mini-rv32ima/UPSTREAM_COMMIT

VERSION := $(shell cat $(VERSION_FILE))
UPSTREAM_COMMIT := $(shell cat $(UPSTREAM_COMMIT_FILE))

BUILD_DIR := build
TARGET := $(BUILD_DIR)/siwa-minirv

UPSTREAM_DIR := third_party/mini-rv32ima
UPSTREAM_HEADER := $(UPSTREAM_DIR)/mini-rv32ima.h

SOURCES := \
	src/siwa_minirv_main.c \
	src/siwa_minirv_core.c \
	src/siwa_minirv_memory.c \
	src/siwa_minirv_csr.c \
	src/siwa_minirv_peripherals.c \
	src/siwa_minirv_protocol.c

HEADERS := \
	src/siwa_minirv_core.h \
	src/siwa_minirv_memory.h \
	src/siwa_minirv_csr.h \
	src/siwa_minirv_peripherals.h \
	src/siwa_minirv_protocol.h

CPPFLAGS += -isystem $(UPSTREAM_DIR)

CPPFLAGS += \
	-DSIWA_MINIRV_VERSION=\"$(VERSION)\"

CPPFLAGS += \
	-DSIWA_MINIRV_UPSTREAM_COMMIT=\"$(UPSTREAM_COMMIT)\"

CFLAGS ?= -O2 -g

CFLAGS += -std=gnu11
CFLAGS += -Wall
CFLAGS += -Wextra
CFLAGS += -Wpedantic

.PHONY: all
all: $(TARGET)

$(TARGET): \
	$(SOURCES) \
	$(HEADERS) \
	$(UPSTREAM_HEADER) \
	$(VERSION_FILE) \
	$(UPSTREAM_COMMIT_FILE)
	@mkdir -p $(BUILD_DIR)
	$(CC) \
		$(CPPFLAGS) \
		$(CFLAGS) \
		$(SOURCES) \
		-o $(TARGET)

.PHONY: test
test: $(TARGET)
	$(TARGET) --version
	$(TARGET) --upstream
	$(TARGET) --self-test
	$(TARGET) --protocol-self-test

.PHONY: clean
clean:
	rm -rf $(BUILD_DIR)

.PHONY: verify-upstream
verify-upstream:
	cd $(UPSTREAM_DIR) && sha256sum -c SHA256SUMS