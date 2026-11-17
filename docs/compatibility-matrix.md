# Registro de compatibilidad disponible

Fecha de revisión: 2026-11-08

Este registro describe únicamente los dispositivos accesibles durante esta revisión. Un emulador no representa un teléfono físico ni valida micrófonos de casco, perfiles Bluetooth o restricciones de fabricantes.

## Estado de implementación: música e intercomunicador

- **Música: 100% implementada en la app** para el alcance del MVP: reproducir, pausar, siguiente/anterior y volumen. Las órdenes usan los controles multimedia y el volumen que Android expone; playlists y búsquedas no forman parte de este alcance.
- **Intercomunicador Bluetooth: integración genérica implementada en la app.** MotoVoice observa los dispositivos de entrada/salida reportados por Android y respeta la ruta que selecciona el sistema. No configura perfiles ni certifica modelos concretos.
- **Validación física: pendiente.** El porcentaje de implementación no equivale a compatibilidad comprobada con todo accesorio. La tabla de abajo conserva los resultados observados y las limitaciones por dispositivo.

| Entorno | Android | Dispositivo/perfil | Resultado observado | Límite |
| --- | --- | --- | --- | --- |
| Android Emulator (AVD `sdk_gphone64_x86_64`) | Android 16, API 36, build `14246511` | Sin accesorio externo; Android expone `speaker` para audio multimedia | APK Debug compila, instala y abre Inicio. Permiso de micrófono concedido. El servicio foreground inicia desde la actividad visible, publica su notificación persistente y llega al estado `Escuchando` con el reconocedor permitido usar red u offline. | El AVD no permite validar una transcripción humana real. No se probaron TTS por intercomunicador ni controles MediaSession reales. |

## Dispositivos no disponibles

- No había teléfonos Android físicos conectados por ADB.
- No había audífonos Bluetooth, manos libres ni intercomunicadores conectados. Q58 Max no fue probado.
- No se verificaron rutas HFP/SCO, A2DP ni BLE_HEADSET en hardware real.
- No había una sesión de reproducción externa ni datos de contacto/telefonía para completar los recorridos de llamada y WhatsApp.

## Conclusión

El registro confirma instalación y que el reconocedor puede entrar en estado de escucha en un único emulador. No permite afirmar que entienda comandos ni compatibilidad con teléfonos comerciales, intercomunicadores económicos o un modelo específico. Las verificaciones físicas y de recorrido permanecen pendientes.
