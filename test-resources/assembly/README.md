# SIWA Assembly Regression Corpus

This directory contains regression cases for the SIWA Eclipse Plugin
Assembly validator.

## Valid

### 01_rv32i_base.S

Covers the supported SIWA RV32I-based hardware instruction subset,
excluding SYSTEM and CSR instructions.

Expected result:

- 0 SIWA errors
- 0 SIWA warnings

### 02_system_csr.S

Covers:

- ECALL
- EBREAK
- MRET
- WFI
- CSRRW
- CSRRS
- CSRRC
- CSRRWI
- CSRRSI
- CSRRCI

Expected result:

- 0 SIWA Assembly errors
- 0 SIWA CSR errors

### 03_pseudo_instructions.S

Covers supported GNU assembler pseudo-instructions.

Expected result:

- 0 SIWA errors
- 0 SIWA warnings

### 04_directives.S

Covers the currently verified GNU assembler directive profile.

Expected result:

- 0 unknown-directive warnings

### 05_labels_comments.S

Covers:

- named labels
- numeric local labels
- local .L labels
- full-line comments
- inline comments

Expected result:

- 0 SIWA errors

## Invalid

### 01_mul_extension.S

MUL belongs to the RISC-V M extension and is not supported by the
current SIWA hardware profile.

Expected result:

- ERROR

### 02_fence.S

FENCE and FENCE.I are not supported by the current SIWA hardware
profile.

Expected result:

- ERROR

### 03_unknown_instruction.S

Contains an intentionally invalid mnemonic.

Expected result:

- ERROR

### 04_unknown_directive.S

Contains a directive that is not part of the currently verified
SIWA GNU assembler directive profile.

Expected result:

- WARNING