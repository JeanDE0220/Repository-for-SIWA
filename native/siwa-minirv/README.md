# SIWA MiniRV

## 1. Descripción

SIWA MiniRV es el backend nativo de ejecución funcional y
arquitectural utilizado por el complemento SIWA para Eclipse.

Su propósito es proporcionar un entorno local para la ejecución
de programas destinados a SIWA, utilizando los artefactos
generados mediante GCC para RISC-V.

El backend se basa en el proyecto mini-rv32ima y utiliza una
adaptación externa para representar las características
arquitecturales de SIWA.

SIWA MiniRV no sustituye la implementación RTL ni el entorno
de simulación Synopsys VCS utilizado como referencia.

## 2. Versión

| Componente | Identificación |
|---|---|
| Backend | SIWA MiniRV |
| Versión | 0.6.0-protocol |
| Etapa nativa | 20.15-F |
| Protocolo | siwa-minirv-jsonl v1 |
| Plataforma de distribución validada | Linux x86_64 |
| Modelo de ejecución | Funcional y arquitectural |

## 3. Dependencia original

El núcleo original utilizado corresponde al proyecto:

https://github.com/cnlohr/mini-rv32ima

Revisión exacta:

```text
84858f58cb41899705e2ff2d6ee3b2d5c0795bfe
```

Los archivos originales incorporados al repositorio son:

```text
third_party/mini-rv32ima/
├── mini-rv32ima.h
├── LICENSE
├── SHA256SUMS
├── UPSTREAM.md
└── UPSTREAM_COMMIT
```

El núcleo upstream se conserva sin modificaciones.

Las adaptaciones correspondientes a SIWA se implementan
mediante módulos externos al núcleo original.

## 4. Descarga independiente de mini-rv32ima

Si se requiere consultar u obtener el proyecto original,
puede descargarse mediante:

```bash
git clone https://github.com/cnlohr/mini-rv32ima.git
cd mini-rv32ima
git checkout --detach 84858f58cb41899705e2ff2d6ee3b2d5c0795bfe
git rev-parse HEAD
```

La revisión obtenida debe coincidir con la indicada anteriormente.

Esta descarga debe realizarse en un directorio independiente,
sin sustituir automáticamente los archivos de third_party.

Si se clona el repositorio completo del complemento SIWA,
los archivos upstream necesarios ya están incluidos.

No es obligatorio descargar nuevamente la dependencia si
los archivos incorporados superan la verificación de integridad.

## 5. Verificación de integridad

Desde la raíz del repositorio SIWA:

```bash
make -C native/siwa-minirv verify-upstream
```

Resultado esperado:

```text
mini-rv32ima.h: OK
LICENSE: OK
```

Si la comprobación falla, debe revisarse la diferencia antes
de construir el backend.

## 6. Requisitos de construcción

- Sistema operativo Linux.
- Compilador C compatible con GNU C11.
- GNU Make.
- Utilidad sha256sum.
- Git, cuando se requiera obtener el código fuente.

En Ubuntu y distribuciones compatibles:

```bash
sudo apt update
sudo apt install build-essential git
```

No se requiere Eclipse ni Java para construir el ejecutable
nativo SIWA MiniRV.

El compilador GCC para RISC-V se utiliza para construir los
programas destinados a SIWA, no para construir el backend
nativo que se ejecuta en la computadora anfitriona.

## 7. Construcción

Desde la raíz del repositorio:

```bash
make -C native/siwa-minirv
```

El ejecutable generado se encuentra en:

```text
native/siwa-minirv/build/siwa-minirv
```

Verificar la versión:

```bash
native/siwa-minirv/build/siwa-minirv --version
```

Resultado esperado:

```text
SIWA MiniRV 0.6.0-protocol
mini-rv32ima upstream: 84858f58cb41899705e2ff2d6ee3b2d5c0795bfe
backend status: siwa-native-protocol-active
```

## 8. Pruebas del backend

Ejecutar:

```bash
make -C native/siwa-minirv test
```

El objetivo test del Makefile ejecuta las comprobaciones:

- --version
- --upstream
- --self-test
- --protocol-self-test

Estas pruebas verifican aspectos del backend nativo y su
protocolo de comunicación.

No sustituyen las pruebas de integración con Eclipse ni
las comparaciones específicas con RTL/VCS.

## 9. Interfaz de línea de comandos

| Argumento | Función |
|---|---|
| --help | Mostrar los comandos y capacidades disponibles |
| --version | Mostrar la versión del backend |
| --upstream | Mostrar la procedencia del núcleo original |
| --self-test | Ejecutar las pruebas internas |
| --protocol-self-test | Ejecutar las pruebas del protocolo |
| --protocol | Iniciar el protocolo JSON Lines |
| --run-bin | Ejecutar una imagen binaria de programa |

Ejemplo de ejecución:

```bash
native/siwa-minirv/build/siwa-minirv \
    --run-bin /ruta/al/program.bin 1000
```

El segundo argumento establece el límite de pasos solicitado.

El archivo program.bin debe corresponder a un programa
construido para la arquitectura y el mapa de memoria de SIWA.

## 10. Arquitectura de integración

```text
Código C / Assembly
        |
        v
GCC para RISC-V
        |
        v
    program.elf
        |
        v
Artefactos de ejecución
        |
        +----------------------+
        |                      |
        v                      v
   program.bin            Paquete VCS
        |                      |
        v                      v
   SIWA MiniRV              VCS / RTL
        |                      |
        +----------+-----------+
                   |
                   v
        Comparación arquitectural
```

El archivo ELF constituye el artefacto de construcción
del cual se derivan los archivos utilizados en los
flujos de ejecución.

La ejecución VCS requiere un entorno externo autorizado.

El complemento prepara los artefactos e importa los
resultados correspondientes, sin ejecutar automáticamente
Synopsys VCS mediante una conexión remota.

## 11. Mapa de memoria

| Región | Dirección inicial | Dirección final |
|---|---|---|
| FETCH | 0x00000000 | 0x000007FF |
| DATA | 0x00000800 | 0x00001FFF |
| SPI | 0x00800000 | 0x00FFFFFF |
| UART | 0x01000000 | 0x017FFFFF |
| Self-FETCH | 0x01800000 | 0x01FFFFFF |

El contador de programa se inicializa en 0x00000000.

El backend realiza comprobaciones de alineación y
accesos a memoria conforme a las políticas implementadas
para SIWA.

## 12. Capacidades del backend nativo

La versión 0.6.0-protocol incorpora:

- Ejecución funcional de programas SIWA.
- Reinicio del contador de programa.
- Validación de accesos FETCH y DATA.
- Validación de alineación BYTE, HALF y WORD.
- Detección de fallos de acceso LOAD y STORE.
- Operaciones Zicsr y lista de CSR admitidos por SIWA.
- Manejo de ECALL, EBREAK y MRET.
- Entrada a traps mediante mtvec.
- Temporizador funcional e interrupciones de máquina.
- Operaciones funcionales del periférico SPI.
- Transporte funcional de paquetes UART.
- Estado WAITING_IO cuando no existe respuesta UART.
- Enrutamiento funcional de Self-FETCH.
- Rechazo de destinos correspondientes a núcleos externos.
- Rechazo de instrucciones RV32M, RV32A y FENCE.
- Tratamiento funcional de WFI como NOP.
- Comunicación mediante JSON Lines.

## 13. Protocolo nativo

La comunicación entre Eclipse y SIWA MiniRV utiliza
mensajes JSON Lines mediante la entrada y salida estándar.

Para iniciar el proceso:

```bash
native/siwa-minirv/build/siwa-minirv --protocol
```

El protocolo admite operaciones de identificación,
carga, reinicio, ejecución acotada, ejecución paso a paso
e inspección del estado arquitectural.

También proporciona mecanismos de inyección de datos
UART RX e inspección de la última transmisión UART.

El backend nativo declara explícitamente que no admite
directamente las capacidades pause, continue y breakpoints.

Estas capacidades deben distinguirse de los mecanismos
de control de ejecución y puntos de interrupción lógicos
gestionados por el complemento Eclipse.

## 14. Limitaciones

SIWA MiniRV es un modelo funcional y arquitectural.

No pretende reproducir:

- Temporización exacta por ciclos del RTL.
- Etapas internas del pipeline.
- Stalls y latencias internas del hardware.
- Formas de onda RTL.
- Temporización serial exacta de UART.
- Comportamiento de múltiples núcleos externos.

Los eventos del temporizador y de los periféricos
corresponden al modelo funcional implementado.

Las comparaciones con VCS deben realizarse considerando
el programa, las condiciones de ejecución y los campos
arquitecturales que sean comparables entre ambos modelos.

## 15. Estructura del código fuente

```text
native/siwa-minirv/
├── Makefile
├── README.md
├── VERSION
├── src/
│   ├── siwa_minirv_main.c
│   ├── siwa_minirv_core.c
│   ├── siwa_minirv_core.h
│   ├── siwa_minirv_memory.c
│   ├── siwa_minirv_memory.h
│   ├── siwa_minirv_csr.c
│   ├── siwa_minirv_csr.h
│   ├── siwa_minirv_peripherals.c
│   ├── siwa_minirv_peripherals.h
│   ├── siwa_minirv_protocol.c
│   └── siwa_minirv_protocol.h
├── third_party/
│   └── mini-rv32ima/
└── build/
    └── siwa-minirv
```

El directorio build contiene archivos generados durante
la construcción y no forma parte del código fuente
versionado.

Los ejecutables destinados a distribución se proporcionan
mediante los paquetes correspondientes del proyecto.

## 16. Limpieza

Para eliminar los archivos generados durante la construcción:

```bash
make -C native/siwa-minirv clean
```

Este comando elimina el directorio build.

Antes de ejecutarlo sobre una versión validada, deben
conservarse los ejecutables y las evidencias correspondientes.

## 17. Licencias y procedencia

El núcleo original mini-rv32ima está sujeto a su licencia MIT.

La licencia original se conserva en:

```text
third_party/mini-rv32ima/LICENSE
```

La procedencia del núcleo se documenta en:

```text
third_party/mini-rv32ima/UPSTREAM.md
third_party/mini-rv32ima/UPSTREAM_COMMIT
```

La licencia MIT del núcleo upstream no establece por sí
misma la licencia de los componentes específicos de SIWA.

La distribución de los componentes propios de SIWA debe
respetar las condiciones de autorización correspondientes.

El código RTL privado de SIWA y el entorno institucional
de Verification no forman parte de esta distribución.

## 18. Información del proyecto

**Proyecto:** Complemento SIWA para Eclipse.

**Autor del complemento:** Jean Paul Dobrosky Espinoza.

**Institución:** Tecnológico de Costa Rica.

**Escuela:** Ingeniería Electrónica.

**Contexto:** Trabajo Final de Graduación (TFG).
