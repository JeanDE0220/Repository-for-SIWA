.text
.globl _start

_start:

    nop

    li   x5, 10
    mv   x6, x5

    la   x7, target
    lla  x8, target

    beqz x5, target
    bnez x5, target

    j    target

target:

    csrr x9, mstatus
    csrw mstatus, x9
    csrs mstatus, x9
    csrc mstatus, x9

    csrwi mstatus, 1
    csrsi mstatus, 1
    csrci mstatus, 1

    call function

function:

    jr x1
    ret
