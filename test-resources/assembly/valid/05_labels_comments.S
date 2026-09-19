.text
.globl _start

_start:

    # Full-line comment

    addi x5, x0, 1       # Inline comment

1:
    addi x5, x5, -1
    bnez x5, 1b

.Llocal:
    nop

loop:
    addi x6, x6, 1
    j loop
