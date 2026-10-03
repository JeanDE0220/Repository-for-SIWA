#include "siwa_minirv_memory.h"

static int
siwa_minirv_memory_width_valid(
    SiwaMiniRVMemoryWidth width)
{
    return
        width == SIWA_MINIRV_MEMORY_WIDTH_BYTE
        || width == SIWA_MINIRV_MEMORY_WIDTH_HALF
        || width == SIWA_MINIRV_MEMORY_WIDTH_WORD;
}

static SiwaMiniRVMemoryValidation
siwa_minirv_memory_result(
    int valid,
    SiwaMiniRVMemoryFault fault,
    uint32_t address,
    SiwaMiniRVMemoryWidth width)
{
    SiwaMiniRVMemoryValidation result;

    result.valid =
        valid;

    result.fault =
        fault;

    result.address =
        address;

    result.width =
        width;

    return result;
}

SiwaMiniRVMemoryValidation
siwa_minirv_memory_validate_fetch(
    uint32_t address)
{
    if ((address & 0x3u) != 0)
    {
        return
            siwa_minirv_memory_result(
                0,
                SIWA_MINIRV_MEMORY_FAULT_MISALIGNED,
                address,
                SIWA_MINIRV_MEMORY_WIDTH_WORD);
    }

    /*
     * FETCH starts at 0x00000000. Since address is uint32_t,
     * no lower-bound comparison is necessary.
     *
     * A complete 32-bit instruction must fit before 0x000007FF.
     */
    if (address >
        (SIWA_MINIRV_FETCH_END - 3u))
    {
        return
            siwa_minirv_memory_result(
                0,
                SIWA_MINIRV_MEMORY_FAULT_ACCESS,
                address,
                SIWA_MINIRV_MEMORY_WIDTH_WORD);
    }

    return
        siwa_minirv_memory_result(
            1,
            SIWA_MINIRV_MEMORY_FAULT_NONE,
            address,
            SIWA_MINIRV_MEMORY_WIDTH_WORD);
}

SiwaMiniRVMemoryValidation
siwa_minirv_memory_validate_data(
    uint32_t address,
    SiwaMiniRVMemoryWidth width)
{
    uint32_t availableBytes;

    if (!siwa_minirv_memory_width_valid(
            width))
    {
        return
            siwa_minirv_memory_result(
                0,
                SIWA_MINIRV_MEMORY_FAULT_ACCESS,
                address,
                width);
    }

    /*
     * SIWA alignment policy:
     *
     * BYTE      -> 1 byte
     * HALFWORD  -> 2 bytes
     * WORD      -> 4 bytes
     */
    if ((address &
         ((uint32_t)width - 1u)) != 0)
    {
        return
            siwa_minirv_memory_result(
                0,
                SIWA_MINIRV_MEMORY_FAULT_MISALIGNED,
                address,
                width);
    }

    /*
     * Stage 20.15-C accepts local LOAD/STORE accesses only inside
     * the confirmed SIWA DATA region.
     *
     * FETCH is not treated as data memory.
     * Peripheral windows are introduced in later stages.
     */
    if (address < SIWA_MINIRV_DATA_START
        || address > SIWA_MINIRV_DATA_END)
    {
        return
            siwa_minirv_memory_result(
                0,
                SIWA_MINIRV_MEMORY_FAULT_ACCESS,
                address,
                width);
    }

    availableBytes =
        SIWA_MINIRV_DATA_END
        - address
        + 1u;

    if ((uint32_t)width >
        availableBytes)
    {
        return
            siwa_minirv_memory_result(
                0,
                SIWA_MINIRV_MEMORY_FAULT_ACCESS,
                address,
                width);
    }

    return
        siwa_minirv_memory_result(
            1,
            SIWA_MINIRV_MEMORY_FAULT_NONE,
            address,
            width);
}

uint8_t
siwa_minirv_memory_load1(
    const uint8_t *image,
    uint32_t offset)
{
    return
        image[offset];
}

int8_t
siwa_minirv_memory_load1_signed(
    const uint8_t *image,
    uint32_t offset)
{
    return
        (int8_t)image[offset];
}

uint16_t
siwa_minirv_memory_load2(
    const uint8_t *image,
    uint32_t offset)
{
    return
        (uint16_t)(
            ((uint16_t)image[offset])
            |
            ((uint16_t)image[offset + 1u] << 8));
}

int16_t
siwa_minirv_memory_load2_signed(
    const uint8_t *image,
    uint32_t offset)
{
    return
        (int16_t)
        siwa_minirv_memory_load2(
            image,
            offset);
}

uint32_t
siwa_minirv_memory_load4(
    const uint8_t *image,
    uint32_t offset)
{
    return
        ((uint32_t)image[offset])
        |
        ((uint32_t)image[offset + 1u] << 8)
        |
        ((uint32_t)image[offset + 2u] << 16)
        |
        ((uint32_t)image[offset + 3u] << 24);
}

void
siwa_minirv_memory_store1(
    uint8_t *image,
    uint32_t offset,
    uint32_t value)
{
    image[offset] =
        (uint8_t)(
            value & 0xFFu);
}

void
siwa_minirv_memory_store2(
    uint8_t *image,
    uint32_t offset,
    uint32_t value)
{
    image[offset] =
        (uint8_t)(
            value & 0xFFu);

    image[offset + 1u] =
        (uint8_t)(
            (value >> 8) & 0xFFu);
}

void
siwa_minirv_memory_store4(
    uint8_t *image,
    uint32_t offset,
    uint32_t value)
{
    image[offset] =
        (uint8_t)(
            value & 0xFFu);

    image[offset + 1u] =
        (uint8_t)(
            (value >> 8) & 0xFFu);

    image[offset + 2u] =
        (uint8_t)(
            (value >> 16) & 0xFFu);

    image[offset + 3u] =
        (uint8_t)(
            (value >> 24) & 0xFFu);
}
