# GDS Móvil 0.13.0 · código 15

Paquete com.gds.movil. Candidato local para el servidor Django 9fc4ec1. Primero validar Django y después distribuir Android. Sin publicación automática.

## Novedades para el usuario

El administrador puede asignar un vehículo al servicio y elegir el conductor de cada visita. Ambas opciones son voluntarias. Desde el reporte puede consultar los viajes de Parque Vehicular y seleccionar los gastos de una comprobación. Antes de confirmar, revise las placas, el viaje, el reporte y el total. Los gastos ya importados se identifican en el desglose.

## Validaciones de la entrega

1. Con JAVA_HOME, Android SDK y OpenSSL disponibles, ejecutar desde la raíz de Android las pruebas locales. La segunda requiere dependencias de Gradle en caché y un directorio local llamado GDS-Mobile.

       python -B tests/android_contract.py C:/xampp/htdocs/GDS-Mobile
       python -B tools/app04.py C:/xampp/htdocs/GDS-Mobile

2. Revisar la firma del APK **distribuido**. El archivo local app-debug.apk 0.12.2 (14) usa Android Debug. Esa copia por sí sola no identifica la instalada. Comparar más adelante con el candidato firmado usando la carpeta Build Tools del SDK.

       python -B tools/check_app05.py D:/Android/Sdk/build-tools/36.0.0 anterior.apk candidato.apk

   Bloquear la publicación si hay diferencias de firma o si el candidato es de depuración. Si los teléfonos usan firma de depuración, planificar la transición a firma de distribución con sincronización y respaldo de capturas, fotos y cola pendientes antes de cualquier reinstalación. Evitar exigir la actualización mientras se resuelve la compatibilidad.

3. Confirmar en Linux que el código 15 esté libre y sea superior a todas las versiones distribuidas. Si ya se usó, cambiar el código antes de compilar y ajustar las pruebas de esta entrega. El servidor acepta hasta 100 MiB y el cliente verifica tamaño, SHA-256, paquete, versión y firma.
4. Probar con VPN y un teléfono piloto antes de publicar. Comprobar instalación sobre la versión anterior, sesión, capturas pendientes, sincronización y HTTPS en https://10.255.100.34:8400. Revisar con administrador la vista previa y con técnico que no tenga acceso. Usar datos simulados fuera de producción para importar.
5. Cuando se autorice, registrar la entrega desde /actualizaciones/ dejando desmarcadas Publicada y Obligatoria. Contrastar el SHA-256 y el tamaño. Publicar primero como opcional tras la aceptación del piloto. Revisar si hay versiones obligatorias anteriores. La app consulta la actualización con sesión y conexión.
6. Si falla, despublicar la entrega y revisar las versiones previas. Despublicar evita nuevas descargas y no desinstala actualizaciones ya aplicadas. Una corrección para dispositivos actualizados requiere un código mayor y la misma firma.
