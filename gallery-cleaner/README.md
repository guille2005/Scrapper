# Limpia Galería (Android)

App para limpiar la galería del móvil. Versión 0.2:

- **Duplicados exactos** (idénticos byte a byte): se ven agrupados y se pueden borrar todos de golpe. El original se queda siempre.
- **Fotos parecidas** (ráfagas, la misma foto reenviada…): se revisan por grupos; la app propone cuál conservar (⭐).
- **Capturas de pantalla, memes, comida y fotos posiblemente borrosas**: se revisan deslizando (**izquierda = borrar**, **derecha = guardar**).
- **Nada se borra sin tu confirmación**: primero la de la app y luego la de Android. Las fotos van a la **papelera del sistema** (recuperables ~30 días).
- Todo se analiza **en el móvil** (huella visual, nitidez y modelos de ML Kit incluidos en la app). **Sin permiso de internet**: GitHub Actions comprueba en cada compilación que el APK no lo pide.
- Requiere **Android 11 o superior**.

## Descargar e instalar desde el móvil

1. Abre en el navegador del móvil: https://github.com/guille2005/Scrapper/releases/tag/limpia-galeria-prueba
2. En "Assets", toca **LimpiaGaleria.apk** para descargarlo.
3. Abre el archivo descargado. Si Android avisa de "orígenes desconocidos", permite instalar apps desde tu navegador (solo hace falta una vez).
4. Instala y abre "Limpia Galería". Dale permiso para ver **todas** las fotos.

Cada vez que se sube un cambio, GitHub Actions compila un APK nuevo y reemplaza ese enlace.
Puedes instalarlo encima del anterior sin desinstalar.

## Cómo se compila

El workflow `.github/workflows/android-apk.yml` compila `assembleRelease` en GitHub y publica el APK
como *pre-release* (`limpia-galeria-prueba`). Al ser pre-release no afecta a las actualizaciones de ScraperCorreos.

`app/pruebas.keystore` es una clave **solo de pruebas** (contraseña pública `limpiagaleria`) para que todas
las compilaciones tengan la misma firma. No sirve para publicar en Google Play.
