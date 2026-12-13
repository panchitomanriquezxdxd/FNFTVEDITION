# Android TV / TV Box (RK3528)

El RK3528 usa una GPU Mali-450: solo tiene OpenGL ES 2.0 y no admite texturas ASTC.

## Compilar

Despues de instalar las dependencias (ver [COMPILING.md](COMPILING.md)), desde la raiz del proyecto:

```sh
git -C .haxelib/lime/git apply --ignore-whitespace ../../../patches/lime-android-gles2.patch
haxelib run lime rebuild android -clean
haxelib run lime build android -release
```

- El parche hace que Lime pruebe OpenGL ES 3.0 y, si no existe, use ES 2.0. Sin el parche el juego no arranca en el RK3528.
- Hay que volver a aplicarlo si se reinstala Lime (`hmm reinstall`).
- No uses `-DEXCLUDE_ARMV7`: muchos TV Box traen Android de 32 bits.
- ASTC queda desactivado en Android. Para equipos que lo soporten: `-DFEATURE_COMPRESSED_TEXTURES`.

## SliceGCD (Options > Abrir SliceGCD)

| Control | Accion |
| --- | --- |
| Flechas | Mover el puntero; en los bordes desplaza la pagina |
| OK / A | Clic (mantener y mover para arrastrar) |
| MENU / Y | Alternar entre puntero y flechas normales |
| ATRAS / B | Pagina anterior; dos veces para salir |
