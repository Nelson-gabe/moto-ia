# Proposal

## Why

Los motociclistas necesitan ejecutar tareas frecuentes sin mirar ni tocar el teléfono, pero Android limita la escucha continua y cada accesorio Bluetooth ofrece capacidades distintas. MotoVoice AI necesita una primera versión útil que funcione con audio Bluetooth estándar y comunique sus límites con honestidad, manteniendo confirmación humana en acciones sensibles.

## What Changes

- Crear una aplicación Android nativa con interfaz oscura de conducción, configuración de permisos y un modo de voz iniciado explícitamente por el usuario.
- Reconocer comandos hablados en español y responder con voz breve; mantener comandos esenciales disponibles sin IA y mostrar una notificación persistente durante la escucha en segundo plano.
- Controlar acciones multimedia estándar mediante controles de sesión/teclas multimedia, sujeto a lo que exponga el reproductor activo.
- Permitir llamadas salientes solo tras identificar el contacto y obtener confirmación verbal; delegar la llamada a la aplicación telefónica del sistema.
- Preparar mensajes WhatsApp desde contactos y apodos locales, leer texto y destinatario, y exigir confirmación verbal antes de abrir WhatsApp con el borrador. El usuario confirma el envío dentro de WhatsApp.
- Usar audio Bluetooth que Android exponga como entrada/salida; informar conexión y ruta observables sin prometer acceso al micrófono, control propietario o reconexión garantizada de modelos específicos.
- Aplazar activación por palabra clave siempre activa, envío autónomo de WhatsApp, navegación guiada, lectura de notificaciones e interpretación por IA.

## Capabilities

### New Capabilities
- `voice-interaction`: sesión de voz, comandos en español, respuestas habladas y comportamiento visible/seguro en segundo plano.
- `media-control`: control multimedia interoperable con sesiones estándar expuestas por aplicaciones reproductoras.
- `call-control`: resolución de contactos y llamadas salientes delegadas con confirmación verbal.
- `whatsapp-draft`: creación y revisión verbal de borradores WhatsApp con envío final bajo control del usuario.
- `driving-settings`: modo conducción, permisos y estado de audio/dispositivos Bluetooth estándar.

### Modified Capabilities

Ninguna. El repositorio no contiene capacidades existentes.

## Impact

Repositorio actualmente vacío; se propone una aplicación Android en Kotlin y Jetpack Compose. Integrará permisos Android de micrófono, contactos, Bluetooth y notificaciones; reconocimiento de voz/TTS del sistema; acciones multimedia Android; intents de llamada y enlace oficial click-to-chat de WhatsApp. El servicio de micrófono deberá iniciarse mientras la app está visible, cumplir el tipo de foreground service y mostrar notificación persistente. La disponibilidad y calidad del reconocimiento sin conexión dependerá del motor instalado. No se usará automatización de accesibilidad ni APIs privadas de WhatsApp.
