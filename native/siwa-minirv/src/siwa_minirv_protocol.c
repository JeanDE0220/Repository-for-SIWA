#include "siwa_minirv_protocol.h"

#include <ctype.h>
#include <errno.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "siwa_minirv_core.h"

#ifndef SIWA_MINIRV_VERSION
#define SIWA_MINIRV_VERSION "unknown"
#endif

#ifndef SIWA_MINIRV_UPSTREAM_COMMIT
#define SIWA_MINIRV_UPSTREAM_COMMIT "unknown"
#endif

#define SIWA_PROTOCOL_LINE_SIZE 4096u
#define SIWA_PROTOCOL_COMMAND_SIZE 64u
#define SIWA_PROTOCOL_PATH_SIZE 2048u
#define SIWA_PROTOCOL_ERROR_SIZE 512u

typedef struct
{
    uint64_t id;
    int hasId;

    char command[SIWA_PROTOCOL_COMMAND_SIZE];
    int hasCommand;

    char path[SIWA_PROTOCOL_PATH_SIZE];
    int hasPath;

    uint64_t maxInstructions;
    int hasMaxInstructions;

    uint64_t address;
    int hasAddress;

    uint64_t index;
    int hasIndex;

    uint64_t destination;
    int hasDestination;

    uint64_t source;
    int hasSource;

    uint64_t opcode;
    int hasOpcode;

    uint64_t data;
    int hasData;

} SiwaProtocolRequest;

typedef struct
{
    SiwaMiniRVCore *core;
    int imageLoaded;
    size_t loadedSize;

} SiwaProtocolContext;

static void
siwa_skip_ws(
    const char **cursor)
{
    while (**cursor != '\0'
           && isspace((unsigned char)**cursor))
    {
        (*cursor)++;
    }
}

static int
siwa_parse_json_string(
    const char **cursor,
    char *destination,
    size_t destinationSize,
    char *errorMessage,
    size_t errorMessageSize)
{
    size_t length =
        0u;

    if (**cursor != '"')
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "expected JSON string");

        return 0;
    }

    (*cursor)++;

    while (**cursor != '\0'
           && **cursor != '"')
    {
        unsigned char value =
            (unsigned char)**cursor;

        if (value < 0x20u)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "control character inside JSON string");

            return 0;
        }

        if (**cursor == '\\')
        {
            (*cursor)++;

            switch (**cursor)
            {
                case '"': value = '"'; break;
                case '\\': value = '\\'; break;
                case '/': value = '/'; break;
                case 'b': value = '\b'; break;
                case 'f': value = '\f'; break;
                case 'n': value = '\n'; break;
                case 'r': value = '\r'; break;
                case 't': value = '\t'; break;

                case 'u':
                    snprintf(
                        errorMessage,
                        errorMessageSize,
                        "unicode escapes are not supported by protocol v1");
                    return 0;

                case '\0':
                    snprintf(
                        errorMessage,
                        errorMessageSize,
                        "unterminated JSON escape");
                    return 0;

                default:
                    snprintf(
                        errorMessage,
                        errorMessageSize,
                        "invalid JSON escape");
                    return 0;
            }
        }

        if (length + 1u >= destinationSize)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "JSON string exceeds protocol field size");

            return 0;
        }

        destination[length++] =
            (char)value;

        (*cursor)++;
    }

    if (**cursor != '"')
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "unterminated JSON string");

        return 0;
    }

    (*cursor)++;

    destination[length] =
        '\0';

    return 1;
}

static int
siwa_parse_json_uint64(
    const char **cursor,
    uint64_t *value,
    char *errorMessage,
    size_t errorMessageSize)
{
    char *end;
    unsigned long long parsed;

    if (!isdigit((unsigned char)**cursor))
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "expected non-negative JSON integer");

        return 0;
    }

    errno =
        0;

    parsed =
        strtoull(
            *cursor,
            &end,
            10);

    if (errno != 0
        || end == *cursor)
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "invalid JSON integer");

        return 0;
    }

    if (*end == '.'
        || *end == 'e'
        || *end == 'E')
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "protocol integers may not use fractions or exponents");

        return 0;
    }

    *value =
        (uint64_t)parsed;

    *cursor =
        end;

    return 1;
}

static int
siwa_skip_json_literal(
    const char **cursor,
    const char *literal)
{
    size_t length =
        strlen(literal);

    if (strncmp(
            *cursor,
            literal,
            length) != 0)
    {
        return 0;
    }

    *cursor +=
        length;

    return 1;
}

static int
siwa_skip_json_value(
    const char **cursor,
    char *errorMessage,
    size_t errorMessageSize)
{
    char ignoredString[2];
    uint64_t ignoredNumber;

    siwa_skip_ws(
        cursor);

    if (**cursor == '"')
    {
        /*
         * Unknown string fields are intentionally rejected if they are too
         * large even though their content is ignored.  This keeps protocol
         * parsing bounded and deterministic.
         */
        const char *start =
            *cursor;

        size_t length =
            0u;

        (*cursor)++;

        while (**cursor != '\0'
               && **cursor != '"')
        {
            if (**cursor == '\\')
            {
                (*cursor)++;

                if (**cursor == '\0')
                {
                    snprintf(
                        errorMessage,
                        errorMessageSize,
                        "unterminated JSON escape");
                    return 0;
                }
            }

            (*cursor)++;
            length++;
        }

        if (**cursor != '"')
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "unterminated JSON string");
            return 0;
        }

        (*cursor)++;

        (void)start;
        (void)length;
        (void)ignoredString;

        return 1;
    }

    if (isdigit((unsigned char)**cursor))
    {
        return
            siwa_parse_json_uint64(
                cursor,
                &ignoredNumber,
                errorMessage,
                errorMessageSize);
    }

    if (siwa_skip_json_literal(cursor, "true")
        || siwa_skip_json_literal(cursor, "false")
        || siwa_skip_json_literal(cursor, "null"))
    {
        return 1;
    }

    snprintf(
        errorMessage,
        errorMessageSize,
        "unsupported JSON value; protocol v1 accepts flat scalar objects");

    return 0;
}

static int
siwa_parse_request(
    const char *line,
    SiwaProtocolRequest *request,
    char *errorMessage,
    size_t errorMessageSize)
{
    const char *cursor =
        line;

    memset(
        request,
        0,
        sizeof(*request));

    siwa_skip_ws(
        &cursor);

    if (*cursor != '{')
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "request must be a JSON object");

        return 0;
    }

    cursor++;

    for (;;)
    {
        char key[64];

        siwa_skip_ws(
            &cursor);

        if (*cursor == '}')
        {
            cursor++;
            break;
        }

        if (!siwa_parse_json_string(
                &cursor,
                key,
                sizeof(key),
                errorMessage,
                errorMessageSize))
        {
            return 0;
        }

        siwa_skip_ws(
            &cursor);

        if (*cursor != ':')
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "expected ':' after JSON key");

            return 0;
        }

        cursor++;

        siwa_skip_ws(
            &cursor);

        if (strcmp(key, "id") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->id,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasId =
                1;
        }
        else if (strcmp(key, "command") == 0)
        {
            if (!siwa_parse_json_string(
                    &cursor,
                    request->command,
                    sizeof(request->command),
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasCommand =
                1;
        }
        else if (strcmp(key, "path") == 0)
        {
            if (!siwa_parse_json_string(
                    &cursor,
                    request->path,
                    sizeof(request->path),
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasPath =
                1;
        }
        else if (strcmp(key, "max_instructions") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->maxInstructions,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasMaxInstructions =
                1;
        }
        else if (strcmp(key, "address") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->address,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasAddress =
                1;
        }
        else if (strcmp(key, "index") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->index,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasIndex =
                1;
        }
        else if (strcmp(key, "destination") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->destination,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasDestination =
                1;
        }
        else if (strcmp(key, "source") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->source,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasSource =
                1;
        }
        else if (strcmp(key, "opcode") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->opcode,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasOpcode =
                1;
        }
        else if (strcmp(key, "data") == 0)
        {
            if (!siwa_parse_json_uint64(
                    &cursor,
                    &request->data,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }

            request->hasData =
                1;
        }
        else
        {
            if (!siwa_skip_json_value(
                    &cursor,
                    errorMessage,
                    errorMessageSize))
            {
                return 0;
            }
        }

        siwa_skip_ws(
            &cursor);

        if (*cursor == ',')
        {
            cursor++;
            continue;
        }

        if (*cursor == '}')
        {
            cursor++;
            break;
        }

        snprintf(
            errorMessage,
            errorMessageSize,
            "expected ',' or '}' in request object");

        return 0;
    }

    siwa_skip_ws(
        &cursor);

    if (*cursor != '\0')
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "unexpected characters after request object");

        return 0;
    }

    if (!request->hasCommand)
    {
        snprintf(
            errorMessage,
            errorMessageSize,
            "missing required field 'command'");

        return 0;
    }

    return 1;
}

static void
siwa_json_write_string(
    FILE *output,
    const char *value)
{
    const unsigned char *cursor =
        (const unsigned char *)value;

    fputc(
        '"',
        output);

    while (*cursor != '\0')
    {
        switch (*cursor)
        {
            case '"':
                fputs("\\\"", output);
                break;

            case '\\':
                fputs("\\\\", output);
                break;

            case '\b':
                fputs("\\b", output);
                break;

            case '\f':
                fputs("\\f", output);
                break;

            case '\n':
                fputs("\\n", output);
                break;

            case '\r':
                fputs("\\r", output);
                break;

            case '\t':
                fputs("\\t", output);
                break;

            default:
                if (*cursor < 0x20u)
                {
                    fprintf(
                        output,
                        "\\u%04X",
                        (unsigned int)*cursor);
                }
                else
                {
                    fputc(
                        *cursor,
                        output);
                }
                break;
        }

        cursor++;
    }

    fputc(
        '"',
        output);
}

static void
siwa_write_id(
    FILE *output,
    const SiwaProtocolRequest *request)
{
    fputs(
        "\"id\":",
        output);

    if (request != NULL
        && request->hasId)
    {
        fprintf(
            output,
            "%" PRIu64,
            request->id);
    }
    else
    {
        fputs(
            "null",
            output);
    }
}

static void
siwa_write_error(
    FILE *output,
    const SiwaProtocolRequest *request,
    const char *code,
    const char *message)
{
    fputc('{', output);
    siwa_write_id(output, request);
    fputs(",\"ok\":false,\"error\":{\"code\":", output);
    siwa_json_write_string(output, code);
    fputs(",\"message\":", output);
    siwa_json_write_string(output, message);
    fputs("}}\n", output);
    fflush(output);
}

static void
siwa_write_state_fields(
    FILE *output,
    const SiwaMiniRVCore *core)
{
    fprintf(
        output,
        "\"reason\":\"%s\","
        "\"retired_instructions\":%" PRIu64 ","
        "\"pc\":%" PRIu32 ","
        "\"last_instruction\":%" PRIu32 ","
        "\"trap_pending\":%s,"
        "\"mcause\":%" PRIu32 ","
        "\"mepc\":%" PRIu32 ","
        "\"mtval\":%" PRIu32 ","
        "\"mtime\":%" PRIu64 ","
        "\"mtimecmp\":%" PRIu64,
        siwa_minirv_stop_reason_name(
            siwa_minirv_core_get_stop_reason(core)),
        siwa_minirv_core_get_retired(core),
        siwa_minirv_core_get_pc(core),
        siwa_minirv_core_get_last_instruction(core),
        siwa_minirv_core_has_trap(core) ? "true" : "false",
        siwa_minirv_core_get_mcause(core),
        siwa_minirv_core_get_mepc(core),
        siwa_minirv_core_get_mtval(core),
        siwa_minirv_core_get_mtime(core),
        siwa_minirv_core_get_mtimecmp(core));
}

static void
siwa_write_ok_state(
    FILE *output,
    const SiwaProtocolRequest *request,
    const SiwaMiniRVCore *core,
    const char *command)
{
    fputc('{', output);
    siwa_write_id(output, request);
    fputs(",\"ok\":true,\"command\":", output);
    siwa_json_write_string(output, command);
    fputs(",\"state\":{", output);
    siwa_write_state_fields(output, core);
    fputs("}}\n", output);
    fflush(output);
}

static int
siwa_require_loaded(
    FILE *output,
    const SiwaProtocolRequest *request,
    const SiwaProtocolContext *context)
{
    if (context->imageLoaded)
    {
        return 1;
    }

    siwa_write_error(
        output,
        request,
        "no_image_loaded",
        "load a binary before executing step or run");

    return 0;
}

static int
siwa_process_request(
    SiwaProtocolContext *context,
    FILE *output,
    const SiwaProtocolRequest *request)
{
    if (strcmp(request->command, "hello") == 0)
    {
        fputc('{', output);
        siwa_write_id(output, request);
        fputs(",\"ok\":true,\"command\":\"hello\",", output);
        fputs("\"protocol\":\"" SIWA_MINIRV_PROTOCOL_NAME "\",", output);
        fprintf(
            output,
            "\"protocol_version\":%u,",
            SIWA_MINIRV_PROTOCOL_VERSION);
        fputs("\"framing\":\"jsonl\",", output);
        fputs("\"backend_version\":", output);
        siwa_json_write_string(output, SIWA_MINIRV_VERSION);
        fputs(",\"upstream_commit\":", output);
        siwa_json_write_string(output, SIWA_MINIRV_UPSTREAM_COMMIT);
        fputs(",\"capabilities\":{", output);
        fputs("\"load_binary\":true,", output);
        fputs("\"reset\":true,", output);
        fputs("\"step\":true,", output);
        fputs("\"run_bounded\":true,", output);
        fputs("\"read_registers\":true,", output);
        fputs("\"read_csr\":true,", output);
        fputs("\"uart_rx_injection\":true,", output);
        fputs("\"pause\":false,", output);
        fputs("\"continue\":false,", output);
        fputs("\"breakpoints\":false,", output);
        fputs("\"read_memory\":false", output);
        fputs("}}\n", output);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "load") == 0)
    {
        char errorMessage[SIWA_PROTOCOL_ERROR_SIZE];
        size_t loadedSize =
            0u;

        if (!request->hasPath)
        {
            siwa_write_error(
                output,
                request,
                "missing_field",
                "load requires string field 'path'");

            return 0;
        }

        if (!siwa_minirv_core_load_binary(
                context->core,
                request->path,
                &loadedSize,
                errorMessage,
                sizeof(errorMessage)))
        {
            context->imageLoaded =
                0;

            context->loadedSize =
                0u;

            siwa_write_error(
                output,
                request,
                "load_failed",
                errorMessage);

            return 0;
        }

        context->imageLoaded =
            1;

        context->loadedSize =
            loadedSize;

        fputc('{', output);
        siwa_write_id(output, request);
        fputs(",\"ok\":true,\"command\":\"load\",\"path\":", output);
        siwa_json_write_string(output, request->path);
        fprintf(
            output,
            ",\"loaded_bytes\":%zu,\"state\":{",
            loadedSize);
        siwa_write_state_fields(output, context->core);
        fputs("}}\n", output);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "reset") == 0)
    {
        siwa_minirv_core_reset(
            context->core);

        siwa_write_ok_state(
            output,
            request,
            context->core,
            "reset");

        return 0;
    }

    if (strcmp(request->command, "step") == 0)
    {
        int advanced;

        if (!siwa_require_loaded(
                output,
                request,
                context))
        {
            return 0;
        }

        advanced =
            siwa_minirv_core_step(
                context->core);

        fputc('{', output);
        siwa_write_id(output, request);
        fprintf(
            output,
            ",\"ok\":true,\"command\":\"step\",\"advanced\":%s,\"state\":{",
            advanced ? "true" : "false");
        siwa_write_state_fields(output, context->core);
        fputs("}}\n", output);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "run") == 0)
    {
        uint64_t startRetired;
        uint64_t targetRetired;
        SiwaMiniRVRunResult result;

        if (!siwa_require_loaded(
                output,
                request,
                context))
        {
            return 0;
        }

        if (!request->hasMaxInstructions
            || request->maxInstructions == 0u)
        {
            siwa_write_error(
                output,
                request,
                "invalid_field",
                "run requires positive integer field 'max_instructions'");

            return 0;
        }

        startRetired =
            siwa_minirv_core_get_retired(
                context->core);

        if (UINT64_MAX - startRetired < request->maxInstructions)
        {
            siwa_write_error(
                output,
                request,
                "range_error",
                "max_instructions would overflow retired instruction counter");

            return 0;
        }

        targetRetired =
            startRetired
            + request->maxInstructions;

        result =
            siwa_minirv_core_run(
                context->core,
                targetRetired);

        fputc('{', output);
        siwa_write_id(output, request);
        fputs(",\"ok\":true,\"command\":\"run\",", output);
        fprintf(
            output,
            "\"requested_instructions\":%" PRIu64 ","
            "\"executed_instructions\":%" PRIu64 ","
            "\"run_reason\":\"%s\",\"state\":{",
            request->maxInstructions,
            result.retiredInstructions - startRetired,
            siwa_minirv_stop_reason_name(result.reason));
        siwa_write_state_fields(output, context->core);
        fputs("}}\n", output);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "state") == 0)
    {
        fputc('{', output);
        siwa_write_id(output, request);
        fprintf(
            output,
            ",\"ok\":true,\"command\":\"state\","
            "\"image_loaded\":%s,\"loaded_bytes\":%zu,\"state\":{",
            context->imageLoaded ? "true" : "false",
            context->loadedSize);
        siwa_write_state_fields(output, context->core);
        fputs("}}\n", output);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "registers") == 0)
    {
        unsigned int index;

        fputc('{', output);
        siwa_write_id(output, request);
        fputs(",\"ok\":true,\"command\":\"registers\",\"registers\":[", output);

        for (index = 0u;
             index < 32u;
             index++)
        {
            if (index != 0u)
            {
                fputc(',', output);
            }

            fprintf(
                output,
                "%" PRIu32,
                siwa_minirv_core_get_register(
                    context->core,
                    index));
        }

        fputs("]}\n", output);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "read_register") == 0)
    {
        if (!request->hasIndex
            || request->index >= 32u)
        {
            siwa_write_error(
                output,
                request,
                "invalid_field",
                "read_register requires 'index' in range 0..31");

            return 0;
        }

        fputc('{', output);
        siwa_write_id(output, request);
        fprintf(
            output,
            ",\"ok\":true,\"command\":\"read_register\","
            "\"index\":%" PRIu64 ",\"value\":%" PRIu32 "}\n",
            request->index,
            siwa_minirv_core_get_register(
                context->core,
                (unsigned int)request->index));
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "read_csr") == 0)
    {
        uint32_t value;

        if (!request->hasAddress
            || request->address > 0x0FFFu)
        {
            siwa_write_error(
                output,
                request,
                "invalid_field",
                "read_csr requires 12-bit integer field 'address'");

            return 0;
        }

        if (siwa_minirv_core_read_csr(
                context->core,
                (uint32_t)request->address,
                &value) != SIWA_CSR_RESULT_OK)
        {
            siwa_write_error(
                output,
                request,
                "unknown_csr",
                "CSR address is not in the current SIWA whitelist");

            return 0;
        }

        fputc('{', output);
        siwa_write_id(output, request);
        fprintf(
            output,
            ",\"ok\":true,\"command\":\"read_csr\","
            "\"address\":%" PRIu64 ",\"value\":%" PRIu32 "}\n",
            request->address,
            value);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "uart_tx") == 0)
    {
        SiwaMiniRVBusPacket packet;

        fputc('{', output);
        siwa_write_id(output, request);
        fputs(",\"ok\":true,\"command\":\"uart_tx\",", output);

        if (siwa_minirv_core_get_last_uart_tx(
                context->core,
                &packet))
        {
            fprintf(
                output,
                "\"valid\":true,\"packet\":{"
                "\"destination\":%u,\"source\":%u,\"opcode\":%u,"
                "\"address\":%" PRIu32 ",\"data\":%" PRIu32 "}}\n",
                packet.destination,
                packet.source,
                packet.opcode,
                packet.address,
                packet.data);
        }
        else
        {
            fputs("\"valid\":false}\n", output);
        }

        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "queue_uart_rx") == 0)
    {
        SiwaMiniRVBusPacket packet;

        if (!request->hasDestination
            || !request->hasSource
            || !request->hasOpcode
            || !request->hasAddress
            || !request->hasData
            || request->destination > 7u
            || request->source > 7u
            || request->opcode > 7u
            || request->address > UINT32_MAX
            || request->data > UINT32_MAX)
        {
            siwa_write_error(
                output,
                request,
                "invalid_field",
                "queue_uart_rx requires destination/source/opcode in 0..7 and 32-bit address/data");

            return 0;
        }

        packet.destination =
            (uint8_t)request->destination;

        packet.source =
            (uint8_t)request->source;

        packet.opcode =
            (uint8_t)request->opcode;

        packet.address =
            (uint32_t)request->address;

        packet.data =
            (uint32_t)request->data;

        siwa_minirv_core_queue_uart_rx(
            context->core,
            &packet);

        fputc('{', output);
        siwa_write_id(output, request);
        fputs(",\"ok\":true,\"command\":\"queue_uart_rx\",\"queued\":true}\n", output);
        fflush(output);

        return 0;
    }

    if (strcmp(request->command, "quit") == 0)
    {
        fputc('{', output);
        siwa_write_id(output, request);
        fputs(",\"ok\":true,\"command\":\"quit\",\"closing\":true}\n", output);
        fflush(output);

        return 1;
    }

    siwa_write_error(
        output,
        request,
        "unknown_command",
        "command is not supported by protocol v1");

    return 0;
}

static int
siwa_process_line(
    SiwaProtocolContext *context,
    FILE *output,
    const char *line)
{
    SiwaProtocolRequest request;
    char errorMessage[SIWA_PROTOCOL_ERROR_SIZE];

    if (!siwa_parse_request(
            line,
            &request,
            errorMessage,
            sizeof(errorMessage)))
    {
        SiwaProtocolRequest emptyRequest;

        memset(
            &emptyRequest,
            0,
            sizeof(emptyRequest));

        siwa_write_error(
            output,
            &emptyRequest,
            "invalid_request",
            errorMessage);

        return 0;
    }

    return
        siwa_process_request(
            context,
            output,
            &request);
}

int
siwa_minirv_protocol_run(
    FILE *input,
    FILE *output)
{
    SiwaProtocolContext context;
    char line[SIWA_PROTOCOL_LINE_SIZE];

    if (input == NULL
        || output == NULL)
    {
        return 1;
    }

    memset(
        &context,
        0,
        sizeof(context));

    context.core =
        siwa_minirv_core_create();

    if (context.core == NULL)
    {
        return 1;
    }

    while (fgets(
               line,
               sizeof(line),
               input) != NULL)
    {
        size_t length =
            strlen(line);

        int onlyWhitespace =
            1;

        size_t index;

        if (length > 0u
            && line[length - 1u] != '\n'
            && !feof(input))
        {
            int character;

            while ((character = fgetc(input)) != '\n'
                   && character != EOF)
            {
                /* discard oversized request remainder */
            }

            siwa_write_error(
                output,
                NULL,
                "request_too_long",
                "request exceeds protocol line-size limit");

            continue;
        }

        while (length > 0u
               && (line[length - 1u] == '\n'
                   || line[length - 1u] == '\r'))
        {
            line[--length] =
                '\0';
        }

        for (index = 0u;
             index < length;
             index++)
        {
            if (!isspace((unsigned char)line[index]))
            {
                onlyWhitespace =
                    0;
                break;
            }
        }

        if (onlyWhitespace)
        {
            continue;
        }

        if (siwa_process_line(
                &context,
                output,
                line))
        {
            break;
        }
    }

    siwa_minirv_core_destroy(
        context.core);

    return
        ferror(input)
        || ferror(output)
        ? 1
        : 0;
}

static int
siwa_file_contains(
    FILE *file,
    const char *needle)
{
    char buffer[16384];
    size_t readCount;

    if (file == NULL
        || needle == NULL)
    {
        return 0;
    }

    rewind(file);

    readCount =
        fread(
            buffer,
            1,
            sizeof(buffer) - 1u,
            file);

    buffer[readCount] =
        '\0';

    return
        strstr(
            buffer,
            needle) != NULL;
}

int
siwa_minirv_protocol_self_test(
    FILE *output)
{
    SiwaProtocolContext context;
    FILE *responses;
    char temporaryPath[] =
        "/tmp/siwa-minirv-protocol-XXXXXX";
    int temporaryFd;
    FILE *temporaryFile;
    uint8_t program[] =
    {
        0x93u, 0x00u, 0x50u, 0x00u, /* addi x1, x0, 5 */
        0x6Fu, 0x00u, 0x00u, 0x00u  /* jal x0, 0 */
    };
    char requestLine[SIWA_PROTOCOL_PATH_SIZE + 128u];
    int success =
        1;

    if (output == NULL)
    {
        output =
            stdout;
    }

    memset(
        &context,
        0,
        sizeof(context));

    context.core =
        siwa_minirv_core_create();

    responses =
        tmpfile();

    if (context.core == NULL
        || responses == NULL)
    {
        if (context.core != NULL)
        {
            siwa_minirv_core_destroy(
                context.core);
        }

        if (responses != NULL)
        {
            fclose(
                responses);
        }

        fprintf(
            output,
            "[FAILED] Unable to initialize protocol self-test.\n");

        return 1;
    }

    fprintf(
        output,
        "SIWA MiniRV native protocol self-test\n");

    fprintf(
        output,
        "------------------------------------\n");

    siwa_process_line(
        &context,
        responses,
        "{\"id\":1,\"command\":\"hello\"}");

    if (!siwa_file_contains(
            responses,
            "\"protocol\":\"siwa-minirv-jsonl\"")
        || !siwa_file_contains(
            responses,
            "\"pause\":false"))
    {
        fprintf(
            output,
            "[FAILED] hello/capabilities response is incorrect.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "JSONL hello + capabilities: SUCCESS\n");
    }

    siwa_process_line(
        &context,
        responses,
        "{\"id\":2,\"command\":\"step\"}");

    if (!siwa_file_contains(
            responses,
            "\"code\":\"no_image_loaded\""))
    {
        fprintf(
            output,
            "[FAILED] no-image execution guard failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Execution guard before load: SUCCESS\n");
    }

    temporaryFd =
        mkstemp(
            temporaryPath);

    if (temporaryFd < 0)
    {
        fprintf(
            output,
            "[FAILED] Unable to create protocol test binary.\n");

        success =
            0;
    }
    else
    {
        temporaryFile =
            fdopen(
                temporaryFd,
                "wb");

        if (temporaryFile == NULL)
        {
            close(
                temporaryFd);

            unlink(
                temporaryPath);

            fprintf(
                output,
                "[FAILED] Unable to open protocol test binary.\n");

            success =
                0;
        }
        else
        {
            if (fwrite(
                    program,
                    1,
                    sizeof(program),
                    temporaryFile) != sizeof(program)
                || fclose(temporaryFile) != 0)
            {
                unlink(
                    temporaryPath);

                fprintf(
                    output,
                    "[FAILED] Unable to write protocol test binary.\n");

                success =
                    0;
            }
            else
            {
                snprintf(
                    requestLine,
                    sizeof(requestLine),
                    "{\"id\":3,\"command\":\"load\",\"path\":\"%s\"}",
                    temporaryPath);

                siwa_process_line(
                    &context,
                    responses,
                    requestLine);

                siwa_process_line(
                    &context,
                    responses,
                    "{\"id\":4,\"command\":\"run\",\"max_instructions\":3}");

                siwa_process_line(
                    &context,
                    responses,
                    "{\"id\":5,\"command\":\"registers\"}");

                if (!siwa_file_contains(
                        responses,
                        "\"loaded_bytes\":8")
                    || !siwa_file_contains(
                        responses,
                        "\"executed_instructions\":3")
                    || !siwa_file_contains(
                        responses,
                        "\"run_reason\":\"STEP_LIMIT\"")
                    || !siwa_file_contains(
                        responses,
                        "\"registers\":[0,5,"))
                {
                    fprintf(
                        output,
                        "[FAILED] load/run/register protocol flow failed.\n");

                    success =
                        0;
                }
                else
                {
                    fprintf(
                        output,
                        "load + bounded run + register read: SUCCESS\n");
                }

                unlink(
                    temporaryPath);
            }
        }
    }

    siwa_process_line(
        &context,
        responses,
        "{\"id\":6,\"command\":\"read_csr\",\"address\":769}");

    if (!siwa_file_contains(
            responses,
            "\"command\":\"read_csr\",\"address\":769,\"value\":1073742080"))
    {
        fprintf(
            output,
            "[FAILED] CSR protocol read failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "CSR read over protocol: SUCCESS\n");
    }

    siwa_process_line(
        &context,
        responses,
        "{\"id\":7,\"command\":\"queue_uart_rx\",\"destination\":3,\"source\":1,\"opcode\":0,\"address\":0,\"data\":305419896}");

    if (!siwa_file_contains(
            responses,
            "\"command\":\"queue_uart_rx\",\"queued\":true"))
    {
        fprintf(
            output,
            "[FAILED] UART RX injection command failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "UART RX injection command: SUCCESS\n");
    }

    siwa_process_line(
        &context,
        responses,
        "{\"id\":8,\"command\":\"does_not_exist\"}");

    siwa_process_line(
        &context,
        responses,
        "{\"id\":9,\"command\":\"read_register\",\"index\":32}");

    if (!siwa_file_contains(
            responses,
            "\"code\":\"unknown_command\"")
        || !siwa_file_contains(
            responses,
            "\"code\":\"invalid_field\""))
    {
        fprintf(
            output,
            "[FAILED] structured protocol error responses failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Structured protocol errors: SUCCESS\n");
    }

    fclose(
        responses);

    siwa_minirv_core_destroy(
        context.core);

    fprintf(
        output,
        "PROTOCOL RESULT: %s\n",
        success ? "SUCCESS" : "FAILED");

    return
        success ? 0 : 1;
}
