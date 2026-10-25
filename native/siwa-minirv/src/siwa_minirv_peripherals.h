#ifndef SIWA_MINIRV_PERIPHERALS_H
#define SIWA_MINIRV_PERIPHERALS_H

#include <stddef.h>
#include <stdint.h>

#include "siwa_minirv_memory.h"

/*
 * Current single-core SIWA bus/endpoints implementation.
 *
 * The current RTL uses address bits [25:23] as the bus destination
 * selector. For CORE_NUMBER=0:
 *
 *   001 -> SPI
 *   010 -> UART
 *   011 -> CORE_0_F (self FETCH)
 *
 * Selectors 100..111 target additional cores and are rejected by the
 * single-core functional backend.
 */
#define SIWA_MINIRV_IO_SPI_START          0x00800000u
#define SIWA_MINIRV_IO_SPI_END            0x00FFFFFFu

#define SIWA_MINIRV_IO_UART_START         0x01000000u
#define SIWA_MINIRV_IO_UART_END           0x017FFFFFu

#define SIWA_MINIRV_IO_SELF_FETCH_START   0x01800000u
#define SIWA_MINIRV_IO_SELF_FETCH_END     0x01FFFFFFu

#define SIWA_MINIRV_IO_SINGLE_CORE_END    0x01FFFFFFu
#define SIWA_MINIRV_BUS_ADDRESS_MAX       0x03FFFFFFu

#define SIWA_MINIRV_SPI_FLASH_SIZE        0x00100000u
#define SIWA_MINIRV_SPI_ERASED_BYTE       0xFFu

#define SIWA_MINIRV_BUS_DEST_SPI          0u
#define SIWA_MINIRV_BUS_DEST_UART         1u
#define SIWA_MINIRV_BUS_DEST_CORE0_FETCH  2u
#define SIWA_MINIRV_BUS_SOURCE_CORE0_DATA 3u

#define SIWA_MINIRV_BUS_READ_4BYTE         0u
#define SIWA_MINIRV_BUS_ERASE_4KB          1u
#define SIWA_MINIRV_BUS_MEM_POINTER        2u
#define SIWA_MINIRV_BUS_START_BOOT         7u

#define SIWA_MINIRV_BUS_WRITE_4BYTE        4u
#define SIWA_MINIRV_BUS_ERASE_64KB         5u
#define SIWA_MINIRV_BUS_ERASE_FULL_CHIP    6u

typedef enum
{
    SIWA_MINIRV_ENDPOINT_NONE = 0,

    SIWA_MINIRV_ENDPOINT_SPI,

    SIWA_MINIRV_ENDPOINT_UART,

    SIWA_MINIRV_ENDPOINT_SELF_FETCH,

    SIWA_MINIRV_ENDPOINT_INVALID_SINGLE_CORE

} SiwaMiniRVPeripheralEndpoint;

typedef enum
{
    SIWA_MINIRV_PERIPHERAL_OK = 0,

    SIWA_MINIRV_PERIPHERAL_WAITING_RESPONSE,

    SIWA_MINIRV_PERIPHERAL_ACCESS_FAULT,

    SIWA_MINIRV_PERIPHERAL_UNSUPPORTED

} SiwaMiniRVPeripheralResult;

typedef struct
{
    uint8_t destination;

    uint8_t source;

    uint8_t opcode;

    uint32_t address;

    uint32_t data;

} SiwaMiniRVBusPacket;

typedef struct
{
    uint8_t spiFlash[SIWA_MINIRV_SPI_FLASH_SIZE];

    uint32_t spiMainAddressPointer;

    int uartTxValid;

    SiwaMiniRVBusPacket uartLastTx;

    int uartRxValid;

    SiwaMiniRVBusPacket uartRx;

} SiwaMiniRVPeripherals;

void
siwa_minirv_peripherals_init(
    SiwaMiniRVPeripherals *state);

void
siwa_minirv_peripherals_reset_runtime(
    SiwaMiniRVPeripherals *state);

SiwaMiniRVPeripheralEndpoint
siwa_minirv_peripherals_decode(
    uint32_t address);

uint8_t
siwa_minirv_peripherals_opcode_for_access(
    int store,
    SiwaMiniRVMemoryWidth width);

uint32_t
siwa_minirv_peripherals_packet_address(
    uint32_t architecturalAddress);

SiwaMiniRVPeripheralResult
siwa_minirv_peripherals_spi_command(
    SiwaMiniRVPeripherals *state,
    uint8_t opcode,
    uint32_t address,
    uint32_t data,
    uint32_t *responseData,
    int *responseValid);

SiwaMiniRVPeripheralResult
siwa_minirv_peripherals_uart_send(
    SiwaMiniRVPeripherals *state,
    const SiwaMiniRVBusPacket *packet);

int
siwa_minirv_peripherals_uart_get_last_tx(
    const SiwaMiniRVPeripherals *state,
    SiwaMiniRVBusPacket *packet);

void
siwa_minirv_peripherals_uart_queue_rx(
    SiwaMiniRVPeripherals *state,
    const SiwaMiniRVBusPacket *packet);

int
siwa_minirv_peripherals_uart_take_rx(
    SiwaMiniRVPeripherals *state,
    SiwaMiniRVBusPacket *packet);

uint32_t
siwa_minirv_peripherals_spi_pointer(
    const SiwaMiniRVPeripherals *state);

#endif

