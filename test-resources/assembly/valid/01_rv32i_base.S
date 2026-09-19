.text
.globl _start

_start:

    # Upper immediate
    lui   x1, 0x1
    auipc x2, 0x1

    # Jumps
    jal   x1, jump_target
    jalr  x0, 0(x1)

jump_target:

    # Branches
    beq   x1, x2, branch_target
    bne   x1, x2, branch_target
    blt   x1, x2, branch_target
    bge   x1, x2, branch_target
    bltu  x1, x2, branch_target
    bgeu  x1, x2, branch_target

branch_target:

    # Loads
    lb    x3, 0(x4)
    lh    x3, 0(x4)
    lw    x3, 0(x4)
    lbu   x3, 0(x4)
    lhu   x3, 0(x4)

    # Stores
    sb    x3, 0(x4)
    sh    x3, 0(x4)
    sw    x3, 0(x4)

    # Immediate ALU
    addi  x5, x6, 1
    slti  x5, x6, 1
    sltiu x5, x6, 1
    xori  x5, x6, 1
    ori   x5, x6, 1
    andi  x5, x6, 1

    # Immediate shifts
    slli  x5, x6, 1
    srli  x5, x6, 1
    srai  x5, x6, 1

    # Register ALU
    add   x5, x6, x7
    sub   x5, x6, x7
    sll   x5, x6, x7
    slt   x5, x6, x7
    sltu  x5, x6, x7
    xor   x5, x6, x7
    srl   x5, x6, x7
    sra   x5, x6, x7
    or    x5, x6, x7
    and   x5, x6, x7

end:
    nop
