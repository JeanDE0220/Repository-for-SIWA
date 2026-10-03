#ifndef SIWA_MINIRV_MEMORY_H
#define SIWA_MINIRV_MEMORY_H

#include <stdint.h>

/*
 * SIWA MiniRV memory baseline.
 *
 * Stage 20.15-C.
 *
 * Architectural regions:
 *
 * FETCH:
 *   0x00000000 - 0x000007FF
 *
 * DATA:
 *   0x00000800 - 0x00001FFF
 *
 * SIWA_MINIRV_LOCAL_IMAGE_SIZE represents the architectural local
 * image size.
 *
 * SIWA_MINIRV_UPSTREAM_STORAGE_SIZE contains four compatibility bytes
 * beyond the architectural image. They are NOT architecturally
 * accessible. They only prevent mini-rv32ima's conservative
 * RAM_SIZE-3 pre-check from rejecting otherwise valid byte/halfword
 * accesses at the end of DATA before it decodes the access width.
 *
 * All architectural accesses are validated by the SIWA wrapper before
 * upstream execution.
 */

#define SIWA_MINIRV_FETCH_START             0x00000000u
#define SIWA_MINIRV_FETCH_END               0x000007FFu

#define SIWA_MINIRV_DATA_START              0x00000800u
#define SIWA_MINIRV_DATA_END                0x00001FFFu

#define SIWA_MINIRV_LOCAL_IMAGE_SIZE        0x00002000u
#define SIWA_MINIRV_UPSTREAM_STORAGE_SIZE   0x00002004u

typedef enum
{
    SIWA_MINIRV_MEMORY_WIDTH_BYTE = 1,
    SIWA_MINIRV_MEMORY_WIDTH_HALF = 2,
    SIWA_MINIRV_MEMORY_WIDTH_WORD = 4

} SiwaMiniRVMemoryWidth;

typedef enum
{
    SIWA_MINIRV_MEMORY_FAULT_NONE = 0,
    SIWA_MINIRV_MEMORY_FAULT_MISALIGNED,
    SIWA_MINIRV_MEMORY_FAULT_ACCESS

} SiwaMiniRVMemoryFault;

typedef struct
{
    int valid;

    SiwaMiniRVMemoryFault fault;

    uint32_t address;

    SiwaMiniRVMemoryWidth width;

} SiwaMiniRVMemoryValidation;

SiwaMiniRVMemoryValidation
siwa_minirv_memory_validate_fetch(
    uint32_t address);

SiwaMiniRVMemoryValidation
siwa_minirv_memory_validate_data(
    uint32_t address,
    SiwaMiniRVMemoryWidth width);

uint8_t
siwa_minirv_memory_load1(
    const uint8_t *image,
    uint32_t offset);

int8_t
siwa_minirv_memory_load1_signed(
    const uint8_t *image,
    uint32_t offset);

uint16_t
siwa_minirv_memory_load2(
    const uint8_t *image,
    uint32_t offset);

int16_t
siwa_minirv_memory_load2_signed(
    const uint8_t *image,
    uint32_t offset);

uint32_t
siwa_minirv_memory_load4(
    const uint8_t *image,
    uint32_t offset);

void
siwa_minirv_memory_store1(
    uint8_t *image,
    uint32_t offset,
    uint32_t value);

void
siwa_minirv_memory_store2(
    uint8_t *image,
    uint32_t offset,
    uint32_t value);

void
siwa_minirv_memory_store4(
    uint8_t *image,
    uint32_t offset,
    uint32_t value);

#endif
