.section .text

.globl _start
.global test_symbol

.equ TEST_VALUE, 4

.align 2

_start:

    nop

.rept 2
    nop
.endr

.word 0x00000013

.org 64

test_symbol:
    nop

.data

value:
    .word 0x12345678

.text

.option norvc

    ret
