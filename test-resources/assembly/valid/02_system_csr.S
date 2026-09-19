.text
.globl _start

_start:

    # SYSTEM
    ecall
    ebreak
    mret
    wfi

    # CSR register forms
    csrrw  x5, mstatus, x6
    csrrs  x5, mstatus, x6
    csrrc  x5, mstatus, x6

    # CSR immediate forms
    csrrwi x5, mstatus, 1
    csrrsi x5, mstatus, 1
    csrrci x5, mstatus, 1

    ret

