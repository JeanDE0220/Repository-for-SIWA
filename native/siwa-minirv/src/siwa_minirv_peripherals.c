#include "siwa_minirv_peripherals.h"

#include <string.h>

static uint32_t
siwa_spi_load4(
    const uint8_t *memory,
    uint32_t address)
{
    return
        ((uint32_t)memory[address])
        |
        ((uint32_t)memory[address + 1u] << 8)
        |
        ((uint32_t)memory[address + 2u] << 16)
        |
        ((uint32_t)memory[address + 3u] << 24);
}

static void
siwa_spi_store4(
    uint8_t *memory,
    uint32_t address,
    uint32_t value)
{
    memory[address] =
        (uint8_t)(value & 0xFFu);

    memory[address + 1u] =
        (uint8_t)((value >> 8) & 0xFFu);

    memory[address + 2u] =
        (uint8_t)((value >> 16) & 0xFFu);

    memory[address + 3u] =
        (uint8_t)((value >> 24) & 0xFFu);
}

static int
siwa_spi_word_fits(
    uint32_t address)
{
    return
        address <=
        (SIWA_MINIRV_SPI_FLASH_SIZE - 4u);
}

static void
siwa_spi_erase_range(
    SiwaMiniRVPeripherals *state,
    uint32_t start,
    uint32_t size)
{
    if (start >= SIWA_MINIRV_SPI_FLASH_SIZE)
    {
        return;
    }

    if (size >
        (SIWA_MINIRV_SPI_FLASH_SIZE - start))
    {
        size =
            SIWA_MINIRV_SPI_FLASH_SIZE - start;
    }

    memset(
        &state->spiFlash[start],
        SIWA_MINIRV_SPI_ERASED_BYTE,
        size);
}

void
siwa_minirv_peripherals_init(
    SiwaMiniRVPeripherals *state)
{
    if (state == NULL)
    {
        return;
    }

    memset(
        state,
        0,
        sizeof(*state));

    memset(
        state->spiFlash,
        SIWA_MINIRV_SPI_ERASED_BYTE,
        sizeof(state->spiFlash));
}

void
siwa_minirv_peripherals_reset_runtime(
    SiwaMiniRVPeripherals *state)
{
    if (state == NULL)
    {
        return;
    }

    /*
     * A core reset does not erase external flash contents.
     * It does reset the current SPI controller pointer and transient UART
     * transport state.
     */
    state->spiMainAddressPointer =
        0u;

    state->uartTxValid =
        0;

    memset(
        &state->uartLastTx,
        0,
        sizeof(state->uartLastTx));

    state->uartRxValid =
        0;

    memset(
        &state->uartRx,
        0,
        sizeof(state->uartRx));
}

SiwaMiniRVPeripheralEndpoint
siwa_minirv_peripherals_decode(
    uint32_t address)
{
    if (address >= SIWA_MINIRV_IO_SPI_START
        && address <= SIWA_MINIRV_IO_SPI_END)
    {
        return
            SIWA_MINIRV_ENDPOINT_SPI;
    }

    if (address >= SIWA_MINIRV_IO_UART_START
        && address <= SIWA_MINIRV_IO_UART_END)
    {
        return
            SIWA_MINIRV_ENDPOINT_UART;
    }

    if (address >= SIWA_MINIRV_IO_SELF_FETCH_START
        && address <= SIWA_MINIRV_IO_SELF_FETCH_END)
    {
        return
            SIWA_MINIRV_ENDPOINT_SELF_FETCH;
    }

    /*
     * Destination selectors 100..111 are external-core destinations in
     * the current bus map. They are not valid in the single-core backend.
     */
    if (address > SIWA_MINIRV_IO_SINGLE_CORE_END
        && address <= SIWA_MINIRV_BUS_ADDRESS_MAX)
    {
        return
            SIWA_MINIRV_ENDPOINT_INVALID_SINGLE_CORE;
    }

    return
        SIWA_MINIRV_ENDPOINT_NONE;
}

uint8_t
siwa_minirv_peripherals_opcode_for_access(
    int store,
    SiwaMiniRVMemoryWidth width)
{
    uint8_t opcode =
        store ? 4u : 0u;

    if (width == SIWA_MINIRV_MEMORY_WIDTH_HALF)
    {
        opcode |=
            2u;
    }
    else if (width == SIWA_MINIRV_MEMORY_WIDTH_BYTE)
    {
        opcode |=
            1u;
    }

    return opcode;
}

uint32_t
siwa_minirv_peripherals_packet_address(
    uint32_t architecturalAddress)
{
    /* Current MBC packet formation uses {2'b00, address[22:0]}. */
    return
        architecturalAddress
        &
        0x007FFFFFu;
}

SiwaMiniRVPeripheralResult
siwa_minirv_peripherals_spi_command(
    SiwaMiniRVPeripherals *state,
    uint8_t opcode,
    uint32_t address,
    uint32_t data,
    uint32_t *responseData,
    int *responseValid)
{
    uint32_t eraseStart;

    if (state == NULL)
    {
        return
            SIWA_MINIRV_PERIPHERAL_ACCESS_FAULT;
    }

    if (responseData != NULL)
    {
        *responseData =
            0u;
    }

    if (responseValid != NULL)
    {
        *responseValid =
            0;
    }

    address &=
        0x00FFFFFFu;

    switch (opcode & 0x7u)
    {
        case SIWA_MINIRV_BUS_READ_4BYTE:

            if (!siwa_spi_word_fits(
                    address))
            {
                return
                    SIWA_MINIRV_PERIPHERAL_ACCESS_FAULT;
            }

            if (responseData != NULL)
            {
                *responseData =
                    siwa_spi_load4(
                        state->spiFlash,
                        address);
            }

            if (responseValid != NULL)
            {
                *responseValid =
                    1;
            }

            return
                SIWA_MINIRV_PERIPHERAL_OK;

        case SIWA_MINIRV_BUS_WRITE_4BYTE:

            /*
             * Current SPI RTL appends WRITE_4BYTE data at
             * main_address_pointer. The packet address does not select the
             * write location.
             *
             * This functional model commits the word immediately instead of
             * reproducing the RTL page buffer and serial write latency.
             */
            if (!siwa_spi_word_fits(
                    state->spiMainAddressPointer))
            {
                return
                    SIWA_MINIRV_PERIPHERAL_ACCESS_FAULT;
            }

            siwa_spi_store4(
                state->spiFlash,
                state->spiMainAddressPointer,
                data);

            state->spiMainAddressPointer +=
                4u;

            return
                SIWA_MINIRV_PERIPHERAL_OK;

        case SIWA_MINIRV_BUS_MEM_POINTER:

            if (responseData != NULL)
            {
                *responseData =
                    state->spiMainAddressPointer
                    &
                    0x00FFFFFFu;
            }

            if (responseValid != NULL)
            {
                *responseValid =
                    1;
            }

            return
                SIWA_MINIRV_PERIPHERAL_OK;

        case SIWA_MINIRV_BUS_ERASE_4KB:

            if ((state->spiMainAddressPointer & 0xFFFu) == 0u
                && state->spiMainAddressPointer >= 0x1000u)
            {
                eraseStart =
                    state->spiMainAddressPointer
                    -
                    0x1000u;
            }
            else
            {
                eraseStart =
                    state->spiMainAddressPointer
                    &
                    ~0xFFFu;
            }

            siwa_spi_erase_range(
                state,
                eraseStart,
                0x1000u);

            state->spiMainAddressPointer =
                eraseStart;

            return
                SIWA_MINIRV_PERIPHERAL_OK;

        case SIWA_MINIRV_BUS_ERASE_64KB:

            if ((state->spiMainAddressPointer & 0xFFFFu) == 0u
                && state->spiMainAddressPointer >= 0x10000u)
            {
                eraseStart =
                    state->spiMainAddressPointer
                    -
                    0x10000u;
            }
            else
            {
                eraseStart =
                    state->spiMainAddressPointer
                    &
                    ~0xFFFFu;
            }

            siwa_spi_erase_range(
                state,
                eraseStart,
                0x10000u);

            state->spiMainAddressPointer =
                eraseStart;

            return
                SIWA_MINIRV_PERIPHERAL_OK;

        case SIWA_MINIRV_BUS_ERASE_FULL_CHIP:

            memset(
                state->spiFlash,
                SIWA_MINIRV_SPI_ERASED_BYTE,
                sizeof(state->spiFlash));

            state->spiMainAddressPointer =
                0u;

            return
                SIWA_MINIRV_PERIPHERAL_OK;

        default:
            return
                SIWA_MINIRV_PERIPHERAL_UNSUPPORTED;
    }
}

SiwaMiniRVPeripheralResult
siwa_minirv_peripherals_uart_send(
    SiwaMiniRVPeripherals *state,
    const SiwaMiniRVBusPacket *packet)
{
    if (state == NULL
        || packet == NULL)
    {
        return
            SIWA_MINIRV_PERIPHERAL_ACCESS_FAULT;
    }

    state->uartLastTx =
        *packet;

    state->uartTxValid =
        1;

    return
        SIWA_MINIRV_PERIPHERAL_OK;
}

int
siwa_minirv_peripherals_uart_get_last_tx(
    const SiwaMiniRVPeripherals *state,
    SiwaMiniRVBusPacket *packet)
{
    if (state == NULL
        || packet == NULL
        || !state->uartTxValid)
    {
        return 0;
    }

    *packet =
        state->uartLastTx;

    return 1;
}

void
siwa_minirv_peripherals_uart_queue_rx(
    SiwaMiniRVPeripherals *state,
    const SiwaMiniRVBusPacket *packet)
{
    if (state == NULL
        || packet == NULL)
    {
        return;
    }

    state->uartRx =
        *packet;

    state->uartRxValid =
        1;
}

int
siwa_minirv_peripherals_uart_take_rx(
    SiwaMiniRVPeripherals *state,
    SiwaMiniRVBusPacket *packet)
{
    if (state == NULL
        || packet == NULL
        || !state->uartRxValid)
    {
        return 0;
    }

    *packet =
        state->uartRx;

    state->uartRxValid =
        0;

    memset(
        &state->uartRx,
        0,
        sizeof(state->uartRx));

    return 1;
}

uint32_t
siwa_minirv_peripherals_spi_pointer(
    const SiwaMiniRVPeripherals *state)
{
    if (state == NULL)
    {
        return 0u;
    }

    return
        state->spiMainAddressPointer;
}
