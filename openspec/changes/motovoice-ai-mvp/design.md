# Design

## Context

El repositorio estaba vacío y no hay aplicación ni decisiones técnicas heredadas. MotoVoice AI será Android primero; se propone Kotlin y Jetpack Compose. La app no controla accesorios propietarios: Android expone perfiles/estados de audio, pero un dispositivo puede ofrecer A2DP solo para salida y HFP para audio bidireccional.

Android 12 limita el inicio de foreground services desde segundo plano. Android 14 exige tipo y permiso `microphone`, y el permiso de micrófono mantiene restricción while-in-use; por eso el servicio se inicia desde actividad visible tras consentimiento. El servicio persistente indica captura activa, pero no garantiza que el fabricante no mate el proceso.

La función Click to Chat de WhatsApp permite abrir chat por número internacional y precargar texto URL-encoded. No proporciona envío silencioso para una app de consumo. Android también limita aperturas de actividades desde segundo plano; un borrador confirmado durante pantalla bloqueada debe esperar una acción desde notificación o actividad visible.

## Goals / Non-Goals

**Goals:**

- Construir una primera app Android utilizable con comandos básicos de voz, feedback TTS, control multimedia, llamadas confirmadas y borradores de WhatsApp.
- Mantener como fuente de verdad las capacidades estándar del sistema y comunicar fallos/rutas no disponibles sin fingir éxito.
- Minimizar permisos y exigir consentimiento explícito para micrófono y contactos.

**Non-Goals:**

- Autoarranque de la captura al reinicio o promesa de funcionamiento tras terminación del proceso.
- Envío automático de mensajes WhatsApp, automatización de accesibilidad o uso de APIs privadas.
- Contestar/rechazar llamadas como app de teléfono predeterminada, navegación GPS, lectura de notificaciones o comprensión conversacional por API de IA.
- Control garantizado de playlists, búsquedas musicales o micrófono de un intercomunicador concreto.

## Decisions

1. **Aplicación nativa Kotlin + Jetpack Compose.** Ofrece acceso directo a permisos, audio, Telecom e intents Android y sirve una interfaz pequeña orientada a estado. Se considera Flutter, pero añadiría una capa de plugins para las APIs críticas de background/audio sin aportar ventaja al MVP.

2. **Sesión explícita con detector local de activación.** La Activity solicita permiso y arranca un Foreground Service de tipo microphone mientras está visible. Durante la espera, Vosk usa una gramática limitada a dos frases editables y captura con `AudioRecord`; el servicio de `SpeechRecognizer` de Android se inicia solo después de detectar una frase. El modelo español de Vosk (Apache 2.0, aproximadamente 39 MB) se descarga una vez y se conserva en almacenamiento privado. Tras la activación, los comandos siguen usando el reconocedor de Android disponible en el dispositivo. La sesión no se inicia desde boot ni tras terminar el proceso. Android aplica restricciones de inicio y permisos while-in-use ([restricciones de inicio](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), [tipo microphone](https://developer.android.com/develop/background-work/services/fgs/service-types)).

3. **Clasificador local de intenciones con LSTM y resguardos deterministas.** El reconocedor de Android convierte voz en texto; una LSTM pequeña clasifica el texto en el dispositivo mediante LiteRT. Se normalizan tildes y puntuación igual que durante el entrenamiento. Solo se enrutan predicciones que superan el umbral de confianza; las demás piden repetir y conservan los comandos exactos de respaldo existentes. La máquina de diálogo y las confirmaciones de llamadas/WhatsApp siguen siendo deterministas y no dependen de la predicción. No se suben audio ni transcripciones a un servicio de IA.

4. **Módulos por capacidad y puertos del sistema.** `VoiceEngine`, `AssistantCore`, `TTSManager`, `SecurityManager`, `ContactsRepository`, `CallManager`, `MusicManager`, `WhatsAppManager`, `BluetoothManager` y `SettingsManager` se separan detrás de interfaces. Compose observa estado; los managers no mantienen lógica de interfaz. El permiso de lectura de contactos se solicita en el primer inicio con explicación; la consulta queda local. Los apodos seleccionan y guardan el identificador y número exactos del contacto para evitar ambigüedad en nombres similares o con emojis.

5. **Música mediante controles multimedia del sistema.** Enviar teclas multimedia/reproducir-paúsar a la sesión activa cuando el sistema y reproductor las acepten; evitar afirmar que se puede elegir cualquier playlist. Para descubrimiento/control general de sesiones hay restricciones de acceso y puede requerirse autorización de Notification Listener. Android define sesiones/controladores como el contrato de transporte ([MediaSession](https://developer.android.com/reference/android/media/session/MediaSession)).

6. **Llamada con confirmación por voz y entrega Android.** Resolver un contacto y repetir nombre antes de pedir confirmación. El permiso `CALL_PHONE` se solicita desde la actividad al abrir la app, nunca desde una acción de notificación durante el flujo de voz. Tras el sí explícito, `TelecomManager.placeCall` entrega la llamada a Android si hay permiso y telefonía disponible; si falta alguno o la operación falla, se ofrece el marcador con el número precargado. La app no toma el rol de dialer para el MVP.

7. **WhatsApp solo con Click to Chat oficial.** Tras leer y confirmar texto y destinatario, formar `https://wa.me/<numero>?text=<texto_codificado>` y abrirlo cuando Android permita UI; caso contrario, notificación accionable. El usuario revisa y pulsa Enviar en WhatsApp. La integración oficial documenta el formato y la precarga, no el envío automatizado ([Click to Chat](https://faq.whatsapp.com/5913398998672934)).

8. **Bluetooth por capacidades anunciadas por Android.** Observar dispositivos/rutas de audio del sistema y usar la ruta seleccionada; no escanear ni emparejar desde la app salvo necesidad demostrada. HFP está orientado al uso manos libres bidireccional; A2DP es streaming de audio de alta calidad. Disponibilidad y selección dependen de Android, fabricante y accesorio ([perfiles Bluetooth Android](https://developer.android.com/develop/connectivity/bluetooth/profiles)). No hay adaptación especial para Q58 Max.

## Risks / Trade-offs

- [La captura local y la música o el micrófono Bluetooth compiten por recursos] → No pedir foco durante la detección pasiva; verificar en teléfonos y auriculares reales porque `AudioRecord`, el ruteo del fabricante y el reconocedor de comandos pueden afectar reproducción o entrada.
- [El modelo español requiere descarga inicial o el dispositivo tiene pocos recursos] → Descargarlo al iniciar la sesión, conservarlo para uso local posterior e informar claramente errores de red o carga.
- [El fabricante del teléfono detiene el servicio o reconocimiento] → Notificación persistente, estado de salud y botón de reanudar; documentar compatibilidad medida por modelo sin prometer inmunidad a restricciones del fabricante.
- [Ruido, viento o micrófonos de casco degradan el reconocimiento] → Frases cortas, repetir ante baja confianza, usar ruta que Android reporta y permitir detener; medir con hardware real antes de ampliar comandos.
- [SpeechRecognizer o red no disponible sin conexión] → Detectar error y declararlo; no mostrar falsa escucha ni aceptar una acción sensible sin transcripción suficiente.
- [Usuarios esperan envío WhatsApp de manos libres completo] → La interfaz y voz distinguen “borrador abierto” de “mensaje enviado”; el usuario realiza el envío final dentro de WhatsApp.
- [Inicio de UI restringido en teléfono bloqueado] → Mantener acción confirmada en una notificación con PendingIntent y continuar solo tras intervención explícita.
- [Acceso a contactos expone datos sensibles] → Explicar el permiso en el primer inicio, ofrecer continuar sin concederlo, consultar localmente solo para selección y resolución, sin subir la agenda a servicios externos.

## Migration Plan

No existe producto desplegado para migrar. Crear el proyecto Android desde cero, implementar verticales pequeños y entregar primero instalación interna. La reversión consiste en desactivar el servicio de conducción y volver a la versión previa; no hay migración de datos salvo preferencias/apodos locales. Antes de distribución, validar permisos y comportamiento en versiones Android objetivo y en varios teléfonos/accesorios representativos.

