# Android TV / TV Box

APK unico con `armeabi-v7a` y `arm64-v8a`, para Android 9 o superior (SDL3, en Lime, no compila para versiones anteriores).

## Obtener el APK

En GitHub: **Actions > Build**, abre la ultima ejecucion correcta y descarga `Funkin-Android-universal`.
Con **Run workflow** (disponible cuando el workflow este en `main`) tambien se pueden pedir APKs separados o publicar una pre-release.

Para actualizar sin desinstalar, crea los secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD` y `ANDROID_KEY_ALIAS`
(la clave y el almacen deben tener la misma contrasena).

## Chips

Los chips se agrupan por GPU (datos segun cada fabricante). El perfil automatico se explica mas abajo.

| GPU | Chips de ejemplo | OpenGL ES | Perfil automatico | Estado esperado |
| --- | --- | --- | --- | --- |
| Mali-400 / 450 | Rockchip RK3228/RK3229, RK3318/RK3328, RK3528; Amlogic S805/S905/S905D/S905X/S905W; Allwinner H3 | 2.0 | Bajo | Arranca con el parche; ver limitacion de texturas |
| Mali-T720 | Allwinner H6 | 3.x | Bajo | Deberia arrancar sin parche; rendimiento justo |
| Mali-T820 / T860 | Amlogic S912; Rockchip RK3399; Realtek RTD1295 | 3.x | Normal | Deberia arrancar sin parche |
| Mali-G31 / G51 / G52 | Amlogic S905X2/X3/X4, S905Y2/Y4, S905W2, S922X, A311D; Allwinner H313/H616/H618; Rockchip RK3566/RK3568/RK3576; Realtek RTD1619 | 3.x | Normal | Sin cambios |
| Mali-G57 / G610 | Amlogic S928X; Rockchip RK3588 | 3.x | Normal | Sin cambios |
| NVIDIA Maxwell | Tegra X1 (Shield TV) | 3.2 | Normal | Sin cambios |

Ningun chip se ha probado en hardware real. Un chip que no aparezca aqui tambien deberia funcionar si su GPU admite OpenGL ES 2.0 o superior y el equipo tiene Android 9 o superior.

### Perfil automatico por GPU

La primera vez que se abre el juego en Android, `DeviceProfile` lee el nombre de la GPU. Si es una GPU debil
(Mali-400/450/470, Mali-T6xx/T720, PowerVR SGX, Vivante, VideoCore IV, Adreno 2xx/3xx o renderizado por software),
activa **Low Quality** y desactiva **Shaders** y **GPU Caching** en Options > Graphics.

- Solo se aplica una vez, asi que luego puedes cambiar cada opcion a mano.
- Si la GPU no se detecta, no cambia nada y lo intenta en el siguiente arranque.
- En el log aparece una linea `[DeviceProfile] GPU "...", max texture size ..., tier ...` con la GPU y el tamano maximo de textura detectados.
- Para volver a aplicarlo, borra los datos de la app.
- Low Quality solo oculta los props del stage marcados con `hideOnLowQuality`.

### Limitacion en Mali-400 / 450

Estas GPU no suelen admitir texturas de mas de 4096 px. Los assets de la version 0.8.7 tienen 16 imagenes mas grandes,
que pueden verse negras o invisibles. Entre ellas:

- `characters/BOYFRIEND` (Boyfriend de la Week 5)
- `characters/gfTankmen` y sus mascaras (Week 7)
- `characters/bfHoldingGF-DEAD`, `characters/pico/explosion-death`
- fondos y animaciones de Sserafim, Weekend 1 y el selector de personajes

## Mods con texturas ASTC

Los mods hechos para movil a veces traen texturas `.astc`, que las GPU Mali-400/450 no pueden decodificar (se ven negras).
Antes de cargar los mods, el juego busca archivos `.astc` en la carpeta `mods` (en subcarpetas tambien) y los convierte solo:

- Decodifica el `.astc` en la CPU (`AstcConverter`, con el decodificador nativo de `source/funkin/util/astc/project/include/AstcDecoder.hpp`) y guarda un `.png` con el mismo nombre.
- Cuando el PNG esta guardado y comprobado, borra el `.astc`. Si falla algo, el `.astc` se queda como estaba.
- Si ya existe un `.png` con ese nombre, se respeta y solo se borra el `.astc`.
- Solo pasa en la primera carga: las siguientes veces ya no quedan `.astc`. Tambien se revisa al recargar mods.
- En el log aparecen lineas `[ASTC] ...` con lo que se convirtio.
- No se aplica en builds con `FEATURE_COMPRESSED_TEXTURES` (iOS), que usan ASTC directamente.
- Limitaciones: no abre mods en `.zip` (descomprimelos), y no soporta ASTC HDR ni 3D (los bloques invalidos salen magenta).

## Compilar en local

Despues de instalar las dependencias (ver [COMPILING.md](COMPILING.md)), desde la raiz del proyecto:

```sh
git -C .haxelib/lime/git apply --ignore-whitespace ../../../patches/lime-android-tv.patch
haxelib run lime rebuild android -release -clean
haxelib run lime build android -release
```

- El parche usa OpenGL ES 2.0 cuando no hay 3.0.
- ASTC queda desactivado en Android. Para equipos que lo soporten: `-DFEATURE_COMPRESSED_TEXTURES`.

## SliceGCD (Options > Abrir SliceGCD)

| Control | Accion |
| --- | --- |
| Flechas | Mover el puntero; en los bordes desplaza la pagina |
| OK / A | Clic (mantener y mover para arrastrar) |
| MENU / Y | Alternar entre puntero y flechas normales |
| ATRAS / B | Pagina anterior; dos veces para salir |
