# SIWA MiniRV
#
# Stage 20.15-A
#
# Builds the native bootstrap executable without
# requiring Eclipse or Java.

SHELL := /bin/sh

CC ?= cc

VERSION_FILE := VERSION
UPSTREAM_COMMIT_FILE := third_party/mini-rv32ima/UPSTREAM_COMMIT

VERSION := $(shell cat $(VERSION_FILE))
UPSTREAM_COMMIT := $(shell cat $(UPSTREAM_COMMIT_FILE))

BUILD_DIR := build
TARGET := $(BUILD_DIR)/siwa-minirv

SOURCE := src/siwa_minirv_main.c

UPSTREAM_DIR := third_party/mini-rv32ima
UPSTREAM_HEADER := $(UPSTREAM_DIR)/mini-rv32ima.h

CPPFLAGS += -isystem $(UPSTREAM_DIR)
CPPFLAGS += -DSIWA_MINIRV_VERSION=\"$(VERSION)\"
CPPFLAGS += -DSIWA_MINIRV_UPSTREAM_COMMIT=\"$(UPSTREAM_COMMIT)\"

CFLAGS ?= -O2 -g
CFLAGS += -std=gnu11
CFLAGS += -Wall
CFLAGS += -Wextra
CFLAGS += -Wpedantic

.PHONY: all
all: $(TARGET)

$(TARGET): $(SOURCE) $(UPSTREAM_HEADER) $(VERSION_FILE) $(UPSTREAM_COMMIT_FILE)
	@mkdir -p $(BUILD_DIR)
	$(CC) $(CPPFLAGS) $(CFLAGS) $(SOURCE) -o $(TARGET)

.PHONY: test
test: $(TARGET)
	$(TARGET) --version
	$(TARGET) --upstream
	$(TARGET) --self-test

.PHONY: clean
clean:
	rm -rf $(BUILD_DIR)

.PHONY: verify-upstream
verify-upstream:
	cd $(UPSTREAM_DIR) && sha256sum -c SHA256SUMS