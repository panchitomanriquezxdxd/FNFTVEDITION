# Android TV / TV Box

APK unico con `armeabi-v7a` y `arm64-v8a`, para Android 7 o superior.

## Obtener el APK

En GitHub: **Actions > Build**, abre la ultima ejecucion correcta y descarga `Funkin-Android-universal`.
Con **Run workflow** (disponible cuando el workflow este en `main`) tambien se pueden pedir APKs separados o publicar una pre-release.

Para actualizar sin desinstalar, crea los secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD` y `ANDROID_KEY_ALIAS`
(la clave y el almacen deben tener la misma contrasena).

## Chips

| GPU | Chips de ejemplo | OpenGL ES | Estado esperado |
| --- | --- | --- | --- |
| Mali-400 / 450 | RK3228/RK3229, RK3318/RK3328, RK3528, Amlogic S805/S905/S905X/S905W, Allwinner H3 | 2.0 | Arranca con el parche; ver limitacion de texturas |
| Mali-G31 o superior | Amlogic S905X2/X3/X4/Y4, Allwinner H313/H616/H618, RK3566 | 3.x | Sin cambios |

Ningun chip se ha probado en hardware real.

### Limitacion en Mali-400 / 450

Estas GPU no suelen admitir texturas de mas de 4096 px. Los assets de la version 0.8.7 tienen 16 imagenes mas grandes,
que pueden verse negras o invisibles. Entre ellas:

- `characters/BOYFRIEND` (Boyfriend de la Week 5)
- `characters/gfTankmen` y sus mascaras (Week 7)
- `characters/bfHoldingGF-DEAD`, `characters/pico/explosion-death`
- fondos y animaciones de Sserafim, Weekend 1 y el selector de personajes

## Compilar en local

Despues de instalar las dependencias (ver [COMPILING.md](COMPILING.md)), desde la raiz del proyecto:

```sh
git -C .haxelib/lime/git apply --ignore-whitespace ../../../patches/lime-android-tv.patch
haxelib run lime rebuild tools
haxelib run lime rebuild android -release -clean
haxelib run lime build android -release
```

- El parche usa OpenGL ES 2.0 cuando no hay 3.0 y compila Lime para Android 7.
- ASTC queda desactivado en Android. Para equipos que lo soporten: `-DFEATURE_COMPRESSED_TEXTURES`.

## SliceGCD (Options > Abrir SliceGCD)

| Control | Accion |
| --- | --- |
| Flechas | Mover el puntero; en los bordes desplaza la pagina |
| OK / A | Clic (mantener y mover para arrastrar) |
| MENU / Y | Alternar entre puntero y flechas normales |
| ATRAS / B | Pagina anterior; dos veces para salir |
