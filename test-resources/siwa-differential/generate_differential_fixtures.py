#!/usr/bin/env python3

import argparse
import copy
import json
from pathlib import Path


def read_json(path: Path):
    with path.open("r", encoding="utf-8") as handle:
        return json.load(handle)


def write_json(directory: Path, name: str, data):
    path = directory / name

    with path.open("w", encoding="utf-8") as handle:
        json.dump(
            data,
            handle,
            indent=2,
            ensure_ascii=False,
        )
        handle.write("\n")

    print(path)


def add4(value):
    if value is None:
        return "0x00000004"

    text = str(value).strip()

    if text.lower().startswith("0x"):
        number = int(text, 16)
    else:
        number = int(text, 16)

    return f"0x{(number + 4) & 0xFFFFFFFF:08X}"


def base_result(minirv, template):
    result = copy.deepcopy(template)

    result["status"] = "SUCCESS"
    result["stopReason"] = minirv.get("stopReason")
    result["pc"] = minirv.get("pc")
    result["lastInstruction"] = minirv.get("lastInstruction")
    result["retiredInstructions"] = minirv.get(
        "retiredInstructions"
    )
    result["mtime"] = None
    result["trapPending"] = minirv.get("trapPending")

    result["registers"] = copy.deepcopy(
        minirv.get("registers", {})
    )

    result["csrs"] = copy.deepcopy(
        minirv.get("csrs", {})
    )

    return result


def main():
    parser = argparse.ArgumentParser(
        description=(
            "Genera resultados VCS controlados para "
            "validar el contrato diferencial SIWA."
        )
    )

    parser.add_argument(
        "--minirv",
        required=True,
        type=Path,
        help="Ruta al siwa-minirv-result.json actual.",
    )

    parser.add_argument(
        "--template",
        required=True,
        type=Path,
        help="Ruta al siwa-vcs-result-template.json exportado.",
    )

    parser.add_argument(
        "--out",
        type=Path,
        default=Path("/tmp/siwa-differential-tests"),
        help="Directorio de salida.",
    )

    args = parser.parse_args()

    minirv = read_json(args.minirv)
    template = read_json(args.template)

    if minirv.get("schema") != "siwa-minirv-result":
        raise SystemExit(
            "El archivo MiniRV no utiliza "
            "schema siwa-minirv-result."
        )

    if template.get("schema") != "siwa-vcs-result":
        raise SystemExit(
            "El template no utiliza "
            "schema siwa-vcs-result."
        )

    if template.get("comparisonTarget") is None:
        raise SystemExit(
            "El template no contiene comparisonTarget. "
            "Ejecute primero MiniRV y vuelva a exportar "
            "el paquete VCS."
        )

    args.out.mkdir(
        parents=True,
        exist_ok=True,
    )

    match = base_result(
        minirv,
        template,
    )

    write_json(
        args.out,
        "01-match.json",
        match,
    )

    execution_mismatch = copy.deepcopy(
        match
    )

    execution_mismatch[
        "comparisonTarget"
    ][
        "sourceExecutionId"
    ] = "different-minirv-execution"

    write_json(
        args.out,
        "02-source-execution-mismatch.json",
        execution_mismatch,
    )

    target_pc_mismatch = copy.deepcopy(
        match
    )

    target_pc_mismatch[
        "comparisonTarget"
    ][
        "pc"
    ] = add4(
        minirv.get("pc")
    )

    write_json(
        args.out,
        "03-target-pc-mismatch.json",
        target_pc_mismatch,
    )

    actual_stop_mismatch = copy.deepcopy(
        match
    )

    current_stop = str(
        minirv.get("stopReason", "")
    ).upper()

    if current_stop == "TEST_COMPLETE":
        alternate_stop = "BREAKPOINT"
    else:
        alternate_stop = "TEST_COMPLETE"

    actual_stop_mismatch[
        "stopReason"
    ] = alternate_stop

    write_json(
        args.out,
        "04-actual-stop-reason-mismatch.json",
        actual_stop_mismatch,
    )

    actual_pc_mismatch = copy.deepcopy(
        match
    )

    actual_pc_mismatch[
        "pc"
    ] = add4(
        minirv.get("pc")
    )

    write_json(
        args.out,
        "05-actual-pc-mismatch.json",
        actual_pc_mismatch,
    )

    elf_mismatch = copy.deepcopy(
        match
    )

    elf_mismatch[
        "artifactIdentity"
    ][
        "elfSha256"
    ] = "0" * 64

    write_json(
        args.out,
        "06-elf-hash-mismatch.json",
        elf_mismatch,
    )

    legacy = copy.deepcopy(
        match
    )

    legacy.pop(
        "comparisonTarget",
        None,
    )

    legacy.pop(
        "comparisonPolicy",
        None,
    )

    write_json(
        args.out,
        "07-legacy.json",
        legacy,
    )

    policy_mismatch = copy.deepcopy(
        match
    )

    policy_mismatch[
        "comparisonPolicy"
    ][
        "stopReasonEquivalence"
    ] = "SEMANTIC"

    write_json(
        args.out,
        "08-policy-mismatch.json",
        policy_mismatch,
    )

    missing_pc = copy.deepcopy(
        match
    )

    missing_pc[
        "pc"
    ] = None

    write_json(
        args.out,
        "09-missing-actual-pc.json",
        missing_pc,
    )

    target_instruction_mismatch = copy.deepcopy(
        match
    )

    target_instruction_mismatch[
        "comparisonTarget"
    ][
        "lastInstruction"
    ] = add4(
        minirv.get("lastInstruction")
    )

    write_json(
        args.out,
        "10-target-last-instruction-mismatch.json",
        target_instruction_mismatch,
    )

    print()
    print("Fixtures diferenciales generados correctamente.")
    print(f"Salida: {args.out}")


if __name__ == "__main__":
    main()
