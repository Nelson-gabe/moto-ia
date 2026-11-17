# Spec Delta

## Purpose

Permite que el motociclista emita comandos breves por voz y reciba respuestas audibles en una sesión de conducción iniciada de forma explícita y compatible con las restricciones de Android.

## ADDED Requirements

### Requirement: Inicio explícito de sesión de voz
La aplicación SHALL solicitar el permiso de micrófono y SHALL iniciar la sesión de voz solo tras una acción visible del usuario mientras la actividad está en primer plano.

#### Scenario: Permiso concedido e inicio
- **WHEN** el usuario concede el micrófono y activa el modo de conducción desde la aplicación visible
- **THEN** la sesión comienza y Android muestra la notificación persistente del servicio activo

#### Scenario: Inicio no permitido desde segundo plano
- **WHEN** la aplicación no está visible e intenta iniciar por sí sola una sesión que captura micrófono
- **THEN** la aplicación no inicia la captura y explica que el usuario debe iniciar el modo desde la aplicación o su notificación permitida

### Requirement: Activación local configurable
La aplicación SHALL esperar una de dos frases configurables usando un detector local y SHALL iniciar el reconocimiento de comandos solo después de detectar una frase durante la sesión explícita activa.

#### Scenario: Espera de la frase de activación
- **WHEN** la sesión de voz está activa y no hay un diálogo de comando pendiente
- **THEN** el detector local escucha las dos frases guardadas sin iniciar `SpeechRecognizer` repetidamente

#### Scenario: Frase de activación reconocida
- **WHEN** el detector reconoce una de las frases guardadas
- **THEN** deja de capturar con el detector, inicia el reconocimiento del comando y procesa el comando con el flujo existente

#### Scenario: Frases editables
- **WHEN** el usuario guarda dos frases distintas en Ajustes
- **THEN** la siguiente sesión activa usa esas frases en la gramática local de activación

#### Scenario: Modelo todavía no descargado
- **WHEN** se inicia por primera vez el detector y el modelo local no existe
- **THEN** la aplicación descarga el modelo español, informa el estado y no aparenta estar lista para activación hasta que pueda cargarlo

#### Scenario: Silencio durante espera
- **WHEN** no se ha detectado una frase de activación
- **THEN** MotoVoice no inicia el reconocedor de comandos ni reproduce el saludo inicial

### Requirement: Comandos básicos en español
La aplicación SHALL reconocer los comandos soportados en español durante la sesión activa y SHALL responder con frases habladas breves que indiquen resultado o falta de comprensión.

#### Scenario: Clasificación local con confianza suficiente
- **WHEN** el reconocedor entrega texto de un comando y el clasificador local LSTM supera el umbral de confianza
- **THEN** la aplicación enruta la intención a su acción disponible sin enviar el texto a un servicio externo

#### Scenario: Clasificación local ambigua
- **WHEN** la confianza del clasificador queda bajo el umbral
- **THEN** la aplicación no ejecuta una acción nueva y solicita repetir el comando

#### Scenario: Acción sensible clasificada
- **WHEN** el clasificador detecta una llamada o un borrador de WhatsApp
- **THEN** la aplicación conserva la resolución de contacto y las confirmaciones explícitas existentes antes de cualquier paso sensible

#### Scenario: Comando reconocido
- **WHEN** el usuario pronuncia un comando compatible durante la sesión activa
- **THEN** la aplicación procesa el comando y confirma verbalmente el resultado o el siguiente paso requerido

#### Scenario: Comando no reconocido
- **WHEN** el reconocimiento no produce una intención soportada
- **THEN** la aplicación no ejecuta una acción y solicita repetir o cancelar con una respuesta breve

### Requirement: Cierre y cancelación por voz
La aplicación SHALL permitir cancelar el flujo actual mediante un comando de cancelación reconocido y SHALL detener la captura cuando el usuario apague el modo de conducción.

#### Scenario: Usuario cancela un flujo
- **WHEN** el usuario dice una frase de cancelación mientras espera un dato o confirmación
- **THEN** el flujo pendiente se descarta sin ejecutar la acción sensible

#### Scenario: Usuario detiene la sesión
- **WHEN** el usuario desactiva el modo de conducción
- **THEN** cesa la captura y se retira la notificación del servicio de voz

### Requirement: Degradación transparente de reconocimiento
La aplicación SHALL informar cuando el motor de voz no esté disponible o no pueda reconocer sin conexión, y SHALL ofrecer los comandos esenciales disponibles en el dispositivo sin afirmar disponibilidad offline si el motor no la garantiza.

#### Scenario: Motor de reconocimiento no disponible
- **WHEN** Android no ofrece un servicio de reconocimiento utilizable
- **THEN** la aplicación informa que los comandos de voz no están disponibles y no aparenta estar escuchando
