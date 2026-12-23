# GDS Móvil para Android

Cliente nativo de GDS-Mobile en Kotlin y Jetpack Compose. Mantener el repositorio privado. La versión de la aplicación se define en `app/build.gradle.kts`.

## Abrir en Android Studio

1. Abre la carpeta que contiene `settings.gradle.kts`.
2. Configura JDK 17 o JBR compatible con AGP 8.7.3 e instala Android SDK Platform 35.
3. Sincroniza el proyecto con el Gradle Wrapper 8.9 incluido. La primera sincronización necesita acceso a las dependencias. En Windows, comprueba la versión con `.\gradlew.bat --version`.

## Configuración privada

Android Studio crea `local.properties` con la ruta local del SDK. Conserva las claves de firma y contraseñas fuera de Git y respáldalas de manera segura. Configura la dirección del servidor en la aplicación. Los APK, respaldos y previsualizaciones locales no forman parte del repositorio.

## Django local

Conserva `DB_NAME=gds_movil_pruebas` y el usuario MySQL de pruebas. Solo en desarrollo, configura `DEBUG=True` y `MOBILE_API_ALLOW_INSECURE_DEV=True`. Agrega los hosts de prueba a la lista existente de `ALLOWED_HOSTS` en `.env` (ejemplo `ALLOWED_HOSTS=localhost,127.0.0.1,10.0.2.2,192.168.1.50` sustituyendo la IP). Reinicia Django: `python manage.py runserver 0.0.0.0:8000`. No expongas este servidor de desarrollo a internet ni uses datos reales en HTTP.

- Emulador: `http://10.0.2.2:8000`.
- Teléfono en misma Wi-Fi: `http://IP_LOCAL_PC:8000` (consulta `ipconfig`; permite TCP 8000 en firewall solo para red privada de pruebas si hace falta).
- Teléfono USB con depuración: `adb reverse tcp:8000 tcp:8000`, después `http://127.0.0.1:8000`.
- Producción: HTTPS válido y ruta hacia servidor por VPN/pasarela autorizada. No desactivar validación TLS. El release rechaza HTTP.

Pulsa Comprobar servidor, después inicia sesión con usuario del sistema (ej. admin2). No hay contraseña ni token precargados en el código.

## Prueba offline

Con sesión iniciada, actualiza reportes. Verifica que hay al menos un reporte de prueba. Desconecta red/VPN o detén Django, pulsa Actualizar reportes y verifica la lectura local. Cierra y vuelve a abrir la app y comprueba el caché. Restablece la red/servidor y pulsa actualizar. También hay reintento de consulta cada minuto mientras la interfaz está activa con sesión. No es WorkManager ni envío en segundo plano.

Se descarga la lista paginada completa y solo se reemplaza el caché en una transacción si termina la descarga. Los reportes están separados por servidor y usuario. El cierre local borra caché y tokens; si no hay red, la revocación remota no queda confirmada. El servidor limita el alcance de los reportes (admin todos, técnicos sus propios registros según API actual). Otros roles no reciben reportes.

## Límites y seguridad

Tokens cifrados AES-GCM con Android Keystore, no se persiste contraseña. Room usa almacenamiento privado sin cifrado adicional; no distribuir con datos de producción hasta incorporar cifrado de datos y bloqueo local por credencial/biometría. El acceso offline restaura una sesión previamente validada durante un máximo previsto de 24 h, comprobado al refrescar o reabrir; no constituye autenticación nueva ni permite comprobar revocaciones sin red. No implementa escritura offline, cola de eventos, fotos, firmas, GPS ni WorkManager. La API actual no admite escritura móvil. El indicador refleja la última comprobación, no una detección instantánea. La compilación y ejecución no se pudieron verificar en el entorno de entrega (sin Android SDK/Gradle y sin descarga de dependencias). Verificar Gradle Sync y Run antes de seguir.
