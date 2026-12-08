# Limpia Galería (Android)

App para limpiar la galería del móvil. Versión 1:

- Detecta **capturas de pantalla** y **duplicados exactos** (mismo contenido byte a byte).
- Las revisas una a una: **desliza a la izquierda = borrar**, **a la derecha = guardar** (también hay botones y "Deshacer").
- Al final ves un **resumen**, confirmas, y Android pide **otra confirmación** antes de mover las fotos a la **papelera del sistema** (recuperables ~30 días).
- **Nada se borra sin tu confirmación.** De cada grupo de duplicados se conserva siempre la copia más antigua.
- Funciona **solo en el móvil**: la app no tiene permiso de internet.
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
