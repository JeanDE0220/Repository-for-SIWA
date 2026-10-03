# 20.15-C - SIWA MiniRV local memory policy

Files in this package replace/add only the native SIWA MiniRV implementation files.

Do NOT replace or edit:
- third_party/mini-rv32ima/mini-rv32ima.h
- third_party/mini-rv32ima/LICENSE
- third_party/mini-rv32ima/SHA256SUMS
- third_party/mini-rv32ima/UPSTREAM_COMMIT
- third_party/mini-rv32ima/UPSTREAM.md

After copying the files into native/siwa-minirv/, run:

make -C native/siwa-minirv clean
make -C native/siwa-minirv
make -C native/siwa-minirv verify-upstream
make -C native/siwa-minirv test
