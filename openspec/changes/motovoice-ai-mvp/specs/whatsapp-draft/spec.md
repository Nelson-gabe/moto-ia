# Spec Delta

## Purpose

Prepara mensajes personales de WhatsApp desde voz y contactos, conservando una revisión verbal completa y el control final del envío en la aplicación oficial.

## ADDED Requirements

### Requirement: Destinatario de WhatsApp resuelto
La aplicación SHALL resolver destinatarios desde contactos autorizados y apodos locales, y SHALL pedir aclaración ante coincidencias ambiguas antes de recopilar el mensaje.

#### Scenario: Destinatario único
- **WHEN** el usuario pide enviar un WhatsApp y existe una coincidencia única con número en formato internacional válido
- **THEN** la aplicación lee el nombre identificado, pide confirmación explícita y solo después solicita el contenido del mensaje

#### Scenario: Inicio guiado por pasos
- **WHEN** el usuario dice que quiere enviar un mensaje por WhatsApp
- **THEN** MotoVoice pregunta por el destinatario, lo identifica y confirma verbalmente el contacto antes de escuchar el mensaje

#### Scenario: Nombre no reconocido
- **WHEN** el nombre dictado no coincide con un contacto o apodo
- **THEN** MotoVoice vuelve a pedir el nombre y mantiene el flujo activo para que el usuario lo intente otra vez

#### Scenario: Número local del contacto
- **WHEN** el contacto tiene un número nacional válido sin prefijo internacional y el teléfono tiene identificada la región de la SIM o del sistema
- **THEN** la aplicación lo convierte al formato internacional para preparar Click to Chat, sin pedir que el usuario edite el contacto

#### Scenario: Destinatario guardado como apodo
- **WHEN** el usuario dicta un apodo vinculado desde Ajustes a un contacto seleccionado de la agenda
- **THEN** la aplicación usa el identificador y número guardados para seleccionar ese destinatario exacto, aunque existan nombres similares o emojis

#### Scenario: Destinatario ambiguo
- **WHEN** hay varias coincidencias de contacto para el nombre dicho
- **THEN** la aplicación enumera opciones breves y no crea un borrador hasta que el usuario elija una inequívocamente

### Requirement: Revisión verbal y confirmación de borrador
La aplicación SHALL leer el destinatario y el mensaje completo, y SHALL exigir confirmación verbal explícita antes de preparar el borrador para WhatsApp.

#### Scenario: Mensaje confirmado
- **WHEN** el usuario confirma el contenido leído mediante una respuesta afirmativa explícita
- **THEN** la aplicación prepara el enlace oficial click-to-chat para el número y texto confirmados

#### Scenario: Confirmación después de leer un mensaje largo
- **WHEN** la aplicación tarda en leer el mensaje dictado antes de pedir confirmación
- **THEN** el tiempo para responder comienza después de terminar la lectura, y MotoVoice vuelve a escuchar la confirmación

#### Scenario: Confirmación con frase afirmativa reconocida
- **WHEN** el usuario responde “sí”, “sí, confirmo”, “de acuerdo” o “está bien” después de escuchar el mensaje
- **THEN** la aplicación acepta la confirmación y prepara el borrador para que se revise y envíe desde WhatsApp

#### Scenario: Mensaje modificado o cancelado
- **WHEN** el usuario pide cambiar el mensaje, corregir el destinatario o cancelar durante la revisión
- **THEN** la aplicación actualiza el dato solicitado y vuelve a leer la propuesta o cierra el flujo sin abrir WhatsApp

### Requirement: Envío final controlado por WhatsApp
La aplicación SHALL usar una interfaz pública de WhatsApp que abra el chat con el texto precargado y SHALL dejar al usuario revisar y enviar dentro de WhatsApp; no SHALL declarar el mensaje enviado solo por preparar o abrir el borrador.

#### Scenario: WhatsApp disponible y actividad visible
- **WHEN** se confirma el borrador y Android permite abrir la interfaz de WhatsApp
- **THEN** se abre el chat con el texto precargado y la aplicación informa que falta pulsar enviar en WhatsApp

#### Scenario: Apertura bloqueada desde segundo plano
- **WHEN** Android impide iniciar WhatsApp desde la sesión de voz en segundo plano o el teléfono está bloqueado
- **THEN** la aplicación conserva el borrador y ofrece una notificación/acción visible que el usuario debe activar para continuar

#### Scenario: WhatsApp no disponible
- **WHEN** no hay una aplicación o enlace de WhatsApp que pueda manejar el borrador
- **THEN** la aplicación no envía el mensaje y comunica que no pudo abrir WhatsApp
