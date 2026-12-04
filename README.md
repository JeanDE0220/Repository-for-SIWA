# SIWA — Complemento para Eclipse

Complemento para la edición, validación, compilación, ejecución y depuración de programas destinados a la arquitectura SIWA. Integra GCC para RISC-V, el backend funcional local SIWA MiniRV y un flujo manual de intercambio y comparación de resultados con el entorno RTL de Synopsys VCS.

## 1. Modalidades de distribución

El [repositorio de código fuente](https://github.com/JeanDE0220/Repository-for-SIWA) contiene el complemento Java, sus recursos de arquitectura y el código del backend nativo SIWA MiniRV. Los paquetes binarios se distribuyen por separado en [Releases](https://github.com/JeanDE0220/Repository-for-SIWA/releases), cuando estén publicados.

| Archivo | Uso |
| --- | --- |
| `siwa-p2-linux-x86_64.zip` | Instalar SIWA en un Eclipse compatible existente. |
| `siwa-eclipse-linux-x86_64.tar.gz` | Distribución independiente de Eclipse con SIWA instalado; utilizar cuando esté disponible en Releases. |
| `SHA256SUMS.txt` | Verificar la integridad de los paquetes de la versión descargada. |
| Código fuente del repositorio | Desarrollar, reconstruir y mantener el complemento y su backend nativo. |

La distribución p2 validada contiene el ejecutable `siwa-minirv`. Para reconstruir el backend desde el código fuente se utiliza el proyecto externo `mini-rv32ima` en la revisión fijada en el repositorio. No debe confundirse el núcleo upstream con el ejecutable SIWA MiniRV adaptado a SIWA.

## 2. Requisitos

- Linux x86_64, entorno gráfico GTK y bibliotecas del sistema compatibles con Eclipse.
- Eclipse IDE con CDT y las dependencias declaradas en `META-INF/MANIFEST.MF`, entre ellas Gson. El entorno de prueba utilizó Eclipse Platform 4.40 y CDT 12.5.
- Java 21 (puede estar incluido en la distribución de Eclipse).
- Toolchain GNU cruzado para RISC-V: `riscv64-unknown-elf-gcc` y GNU Binutils correspondientes.
- Para reconstruir el backend nativo: GCC del host, GNU Make y Git.
- Synopsys VCS y el entorno de verificación autorizado únicamente para las pruebas RTL externas; no son necesarios para la ejecución local.

En Ubuntu/Debian, instalar las herramientas necesarias:

```bash
sudo apt update
sudo apt install build-essential git gcc-riscv64-unknown-elf binutils-riscv64-unknown-elf
```

Si Eclipse no dispone de Java 21, instalar un runtime compatible, por ejemplo:

```bash
sudo apt install openjdk-21-jdk
```

Comprobar las herramientas:

```bash
java -version
gcc --version
make --version
riscv64-unknown-elf-gcc --version
riscv64-unknown-elf-objdump --version
riscv64-unknown-elf-nm --version
command -v riscv64-unknown-elf-gcc
```

El perfil de compilación de SIWA utiliza `-march=rv32i_zicsr -mabi=ilp32`. El prefijo `riscv64-unknown-elf` no impide generar código RV32 con estos parámetros.

## 3. Instalación mediante el repositorio p2

1. Obtener `siwa-p2-linux-x86_64.zip` y `SHA256SUMS.txt` de la misma versión publicada.
2. Comprobar la integridad del ZIP desde el directorio de descarga:

   ```bash
   sha256sum -c --ignore-missing SHA256SUMS.txt
   unzip -t siwa-p2-linux-x86_64.zip
   ```

   Confirmar que el archivo correspondiente se verificó correctamente. No continuar si el hash no coincide.
3. Descargar un [Eclipse IDE compatible](https://www.eclipse.org/downloads/packages/) si no se dispone de uno. Se recomienda Eclipse IDE for C/C++ Developers con las dependencias requeridas.
4. Iniciar Eclipse y seleccionar un workspace.
5. Abrir **Help > Install New Software... > Add...**.
6. Asignar el nombre `SIWA - Repositorio local` y seleccionar **Archive...** para elegir el ZIP. Si se descomprimió previamente, utilizar **Local...** y elegir el directorio que contiene los metadatos p2 (`artifacts.jar` y `content.jar` en la distribución validada).
7. Expandir **SIWA - Herramientas de desarrollo** y seleccionar **SIWA - Complemento para Eclipse**.
8. Presionar **Next**, revisar los componentes y términos de instalación, y finalizar mediante **Finish**.
9. Si aparece una advertencia de artefactos sin firma, verificar el origen, los hashes y los identificadores `cr.ac.tec.siwa.feature` y `cr.ac.tec.siwa.eclipse`. Autorizar únicamente el contenido de confianza.
10. Reiniciar Eclipse cuando lo solicite.
11. En **Help > About Eclipse IDE > Installation Details**, comprobar la feature en **Installed Software** y el complemento `cr.ac.tec.siwa.eclipse` en **Plug-ins**.

El paquete p2 probado el 22 de noviembre de 2026 corresponde a la versión `1.0.0.202611162040`. El ejecutable SIWA MiniRV se encuentra dentro del complemento. No es necesario instalar un simulador upstream adicional para utilizar ese paquete validado.

## 4. Eclipse independiente con SIWA

Esta modalidad evita instalar manualmente el complemento p2 sobre otro Eclipse. Utilizarla cuando el paquete independiente haya sido publicado y validado como distribución reubicable.

Descargar `siwa-eclipse-linux-x86_64.tar.gz` y verificar su hash con `SHA256SUMS.txt` de la misma versión. Descomprimir en un directorio de usuario y ejecutar Eclipse con un workspace nuevo:

```bash
mkdir -p "$HOME/siwa"
tar -xzf siwa-eclipse-linux-x86_64.tar.gz -C "$HOME/siwa"
"$HOME/siwa/eclipse/eclipse" -data "$HOME/siwa/workspace"
```

Comprobar el complemento en **Help > About Eclipse IDE > Installation Details**. Instalar el toolchain RISC-V del apartado 2 aunque Eclipse y MiniRV ya estén incluidos en el paquete.

No es necesario importar el código fuente del complemento para utilizar esta modalidad.

## 5. Construcción desde el código fuente

Esta sección está destinada a desarrolladores. Para una instalación de usuario, utilizar el apartado 3 o 4.

### 5.1. Obtener el repositorio

```bash
git clone https://github.com/JeanDE0220/Repository-for-SIWA.git
cd Repository-for-SIWA
```

Si el repositorio es privado, se requiere autorización de acceso. Para reproducir una distribución concreta, seleccionar el tag o commit de código fuente asociado a esa versión publicada.

### 5.2. Obtener la dependencia externa mini-rv32ima

SIWA MiniRV se basa en el proyecto [mini-rv32ima de Charles Lohr](https://github.com/cnlohr/mini-rv32ima), fijado en el commit:

```text
84858f58cb41899705e2ff2d6ee3b2d5c0795bfe
```

El repositorio SIWA conserva los archivos upstream necesarios (`mini-rv32ima.h` y `LICENSE`) en `native/siwa-minirv/third_party/mini-rv32ima/`, junto con `UPSTREAM_COMMIT`, `UPSTREAM.md` y `SHA256SUMS`. Comprobar su integridad:

```bash
make -C native/siwa-minirv verify-upstream
```

Para descargar por separado el código upstream completo, consultar su implementación o recuperar una copia de referencia, ejecutar desde la raíz del repositorio SIWA:

```bash
UPSTREAM_DIR=$(mktemp -d)
git clone https://github.com/cnlohr/mini-rv32ima.git "$UPSTREAM_DIR/mini-rv32ima"
git -C "$UPSTREAM_DIR/mini-rv32ima" checkout --detach 84858f58cb41899705e2ff2d6ee3b2d5c0795bfe
git -C "$UPSTREAM_DIR/mini-rv32ima" rev-parse HEAD
```

Esta descarga es independiente del repositorio SIWA. No sustituir el núcleo vendorizado por una revisión más reciente ni ejecutar el simulador upstream como reemplazo del backend SIWA. Si faltan archivos vendorizados, recuperar los correspondientes al commit indicado, conservar la licencia original y verificar `SHA256SUMS` antes de construir. Si ya están presentes y pasan la verificación, no es necesario descargarlos nuevamente para compilar.

### 5.3. Compilar SIWA MiniRV

Desde la raíz del repositorio:

```bash
make -C native/siwa-minirv
make -C native/siwa-minirv test
make -C native/siwa-minirv verify-upstream
native/siwa-minirv/build/siwa-minirv --version
native/siwa-minirv/build/siwa-minirv --upstream
```

El ejecutable generado se encuentra en:

```text
native/siwa-minirv/build/siwa-minirv
```

Versión validada: `0.6.0-protocol`; protocolo `siwa-minirv-jsonl v1`. El directorio `build/` contiene archivos generados y no se versiona en Git. `build.properties` incluye el ejecutable en la exportación del complemento.

Para utilizar explícitamente un backend SIWA MiniRV construido por separado, puede definirse `SIWA_MINIRV_EXECUTABLE` antes de iniciar Eclipse, con la ruta absoluta al ejecutable SIWA adaptado. No utilizar esta variable al comprobar que una distribución funciona con su propio backend empaquetado.

### 5.4. Importar y ejecutar el complemento en Eclipse PDE

Utilizar un Eclipse con Java 21, CDT, Gson y Plug-in Development Environment (PDE), en un workspace de desarrollo separado del de uso normal.

1. Abrir **File > Import... > General > Existing Projects into Workspace**.
2. Seleccionar el directorio del repositorio clonado e importar `cr.ac.tec.siwa.eclipse`.
3. Verificar que las dependencias de `META-INF/MANIFEST.MF` estén disponibles y que no haya errores de compilación Java.
4. Verificar que el ejecutable `native/siwa-minirv/build/siwa-minirv` exista y tenga permiso de ejecución.
5. Seleccionar el proyecto y utilizar **Run As > Eclipse Application** para abrir una instancia de prueba del complemento.

Para reconstruir el repositorio p2 se requieren, además, los proyectos PDE de feature `cr.ac.tec.siwa.feature` y de actualización `cr.ac.tec.siwa.update`, con `feature.xml`, `build.properties`, `site.xml` y `category.xml`. Importarlos desde la configuración de distribución incluida con la versión de código fuente, cuando esté disponible. Exportar mediante **File > Export... > Plug-in Development > Deployable features**, seleccionar la feature, habilitar **Generate p2 repository** y la categorización con `category.xml`. Auditar los JAR y probar el paquete en una instalación independiente antes de distribuirlo.

## 6. Crear un proyecto y habilitar SIWA

El complemento no registra un asistente de creación de proyectos denominado SIWA. El flujo validado es:

1. Abrir **File > New > Other... > General > Project**.
2. Escribir `SIWA_Prueba_Instalacion` y presionar **Finish**.
3. En **Project Explorer**, hacer clic derecho sobre el proyecto.
4. Seleccionar **SIWA > Habilitar soporte SIWA**.
5. Confirmar el mensaje de habilitación exitosa. SIWA prepara el proyecto para la edición C y Content Assist; no es necesario convertirlo manualmente a un proyecto C/C++.

## 7. Prueba funcional básica

Crear `main.c` mediante **New > File** y guardar:

```c
volatile unsigned int siwa_resultado = 0;

int main(void)
{
    volatile unsigned int a = 7;
    volatile unsigned int b = 5;
    siwa_resultado = a + b;

    while (1)
    {
        __asm__ volatile ("nop");
    }
    return 0;
}
```

Desde el menú contextual del proyecto, ejecutar en orden:

1. **SIWA > Validar proyecto SIWA**.
2. **SIWA > Ejecutar GCC Check de SIWA**.
3. **SIWA > Generar archivos objeto SIWA**.
4. **SIWA > Generar ELF de SIWA**.
5. **SIWA > Ejecutar con SIWA MiniRV**.

Los resultados esperados son cero errores de validación, `SUCCESS` en GCC Check, Object Build y generación del ELF, y una ejecución MiniRV exitosa sin trap pendiente para este programa. Los artefactos de construcción se generan en `.siwa/build/`, incluyendo `program.elf`, `program.bin`, `program.map`, `program.lst`, `manifest.json`, `startup.S` y `linker.ld`.

El resultado esperado de `siwa_resultado` es 12 (`0x0000000C`). El ciclo infinito es intencional; una ejecución acotada puede finalizar con `STEP_LIMIT`. No implica que el programa haya terminado naturalmente.

## 8. Depuración, Assembly y herramientas adicionales

**SIWA > Iniciar depuración con SIWA MiniRV** permite observar el PC, instrucciones retiradas, registros y contexto de desensamblado. Los controles son **Step**, **Continuar**, **Pausar**, **Reset** y **Detener**. Utilizar Pausar o Detener en programas con ciclos infinitos.

Para comprobar la integración C + Assembly, agregar `siwa_assembly.S` mediante **SIWA > Agregar código Assembly SIWA...** y utilizar una función externa sin definir `_start`:

```asm
    .text
    .globl siwa_function
siwa_function:
    addi a0, a0, 7
    ret
```

En `main.c`, declarar `extern unsigned int siwa_function(unsigned int valor);` y sustituir la asignación por `siwa_resultado = siwa_function(5u);`. Guardar, detener cualquier sesión anterior, reconstruir los objetos y el ELF, e iniciar una nueva ejecución. GCC Check comprueba C; Object Build procesa `.c`, `.S` y `.s`. El resultado esperado sigue siendo 12.

Otras herramientas disponibles desde el menú SIWA:

- **Abrir compatibilidad SIWA**: consultar y gestionar el registro de funciones y bibliotecas compatibles.
- **Abrir mapa de memoria SIWA**: consultar las regiones y restricciones documentadas; no equivale a leer el contenido de RAM.
- **Abrir puntos de interrupción lógicos SIWA**: administrar puntos de interrupción y prueba resueltos mediante ELF/DWARF.

Para probar un punto lógico, seleccionar una línea ejecutable, agregar el punto mediante el menú SIWA, regenerar el ELF, verificar su resolución e iniciar una sesión nueva. No constituye un mecanismo de detención física del hardware.

## 9. Integración con VCS

1. Generar el ELF y seleccionar **SIWA > Exportar paquete para VCS**.
2. Transferir el paquete de `.siwa/vcs/export/` al entorno autorizado de verificación RTL.
3. Ejecutar VCS externamente siguiendo el procedimiento del entorno de verificación.
4. Seleccionar **SIWA > Importar resultado VCS** para cargar un resultado compatible.
5. Seleccionar **SIWA > Comparar SIWA MiniRV con VCS** para contrastar resultados de ejecuciones comparables, basadas en los mismos artefactos y condiciones.

El complemento no incluye RTL ni Verification, no realiza conexiones SSH ni ejecuta VCS de forma remota automática. MiniRV es un modelo funcional/arquitectónico, no un simulador preciso a nivel de ciclos. La comparación se limita a los campos comparables y a las condiciones evaluadas.

## 10. Solución de problemas

| Situación | Acción |
| --- | --- |
| SIWA no aparece en el asistente New Project | Crear un proyecto general y habilitar SIWA desde su menú contextual. |
| El menú SIWA no aparece | Verificar la instalación en Installation Details y reiniciar Eclipse. |
| No se encuentra GCC RISC-V | Comprobar `command -v riscv64-unknown-elf-gcc` y la ruta configurada. |
| MiniRV no inicia | Revisar el ELF, el log de Eclipse y el ejecutable del backend. Si se trabaja desde el código fuente, compilarlo según el apartado 5. |
| Continuar no termina | Revisar si existe un ciclo infinito; utilizar Pausar o Detener. |
| Un breakpoint no se resuelve | Reconstruir el ELF con información DWARF y comprobar su resolución. |
| Aparecen marcadores antiguos de CDT | Reconstruir el índice mediante Index > Rebuild. |
| No se pueden comparar resultados VCS | Comprobar la importación, los artefactos, el formato y las condiciones de ejecución. |

## 11. Validación y alcance

La distribución p2 fue instalada en una instancia independiente de Eclipse y se comprobó la habilitación de SIWA, validación, GCC Check, construcción de objetos y ELF, ejecución MiniRV, integración C + Assembly, depuración, registro de compatibilidad, mapa de memoria y exportación VCS. Las comprobaciones de almacenamiento, puntos lógicos, importación y comparación VCS fueron confirmadas posteriormente como completadas. La validación no implica equivalencia universal con RTL ni certifica automáticamente una nueva exportación o un paquete Eclipse reubicado.

La versión de prueba utilizó SIWA MiniRV `0.6.0-protocol` y la revisión upstream fijada en el apartado 5. Los hashes de cada distribución publicada deben corresponder a sus archivos reales; una nueva compilación requiere una nueva verificación.

## 12. Autoría y licencias

**Autor del complemento:** Jean Paul Dobrosky Espinoza.

**Institución:** Tecnológico de Costa Rica, Escuela de Ingeniería Electrónica.

**Proyecto:** Trabajo Final de Graduación.

El núcleo `mini-rv32ima` es un proyecto externo. Su licencia original y atribución se conservan en `native/siwa-minirv/third_party/mini-rv32ima/LICENSE` y `UPSTREAM.md`. Eclipse y sus componentes mantienen sus respectivas licencias y avisos. El código y los recursos institucionales no autorizados para redistribución quedan fuera de esta entrega.
