# Spec Delta

## Purpose

Gestiona solicitudes de llamadas salientes mediante contactos autorizados y confirmación verbal explícita antes de entregar la llamada a Android.

## ADDED Requirements

### Requirement: Permiso y elección local de contactos
La aplicación SHALL solicitar el permiso de lectura de contactos durante el primer inicio con una explicación clara y SHALL permitir elegir un contacto y número de la agenda para crear apodos.

#### Scenario: Primer inicio
- **WHEN** se abre la app por primera vez sin permiso de contactos
- **THEN** se explica el uso local de la agenda y se ofrece abrir el diálogo de permiso de Android sin bloquear el resto de la app si el usuario lo deniega

#### Scenario: Selección de contacto para apodo
- **WHEN** el usuario configura un apodo
- **THEN** selecciona una fila de la lista local de contactos con teléfono, y la app guarda su identificador y número para resolver exactamente esa persona aunque haya nombres similares o emojis

#### Scenario: Permiso bloqueado por Android
- **WHEN** Android ya no muestra el diálogo de permiso
- **THEN** la app informa cómo habilitar Contactos en Ajustes del sistema y permite cerrar el aviso

### Requirement: Resolución de contacto para llamada
La aplicación SHALL buscar coincidencias en los contactos autorizados y apodos configurados localmente, y SHALL pedir aclaración si el resultado es ambiguo.

#### Scenario: Contacto único
- **WHEN** el usuario solicita llamar a un nombre que coincide con un único contacto y número utilizable
- **THEN** la aplicación pronuncia el nombre identificado y solicita confirmación verbal

#### Scenario: Coincidencias múltiples
- **WHEN** el nombre o apodo coincide con más de un contacto posible
- **THEN** la aplicación presenta las opciones por voz y no inicia una llamada hasta que el usuario elija una de forma inequívoca

### Requirement: Confirmación obligatoria de llamada
La aplicación SHALL requerir una confirmación verbal afirmativa asociada al contacto identificado antes de iniciar cada llamada saliente.

#### Scenario: Llamada confirmada
- **WHEN** el usuario confirma verbalmente el contacto anunciado dentro del tiempo de espera
- **THEN** la aplicación entrega la llamada al sistema Android usando el número seleccionado

#### Scenario: Llamada cancelada o sin respuesta
- **WHEN** el usuario cancela, responde negativamente o no confirma
- **THEN** la aplicación no inicia la llamada y cierra el flujo pendiente

### Requirement: Permiso y entrega al sistema telefónico
La aplicación SHALL solicitar el permiso de llamada directa desde la actividad al abrirse y SHALL respetarlo durante la sesión de voz, sin solicitarlo mediante una acción de notificación. Para llamadas directas iniciadas por MotoVoice, SHALL solicitar también el permiso de estado del teléfono para detectar el fin de la llamada y reanudar la escucha. Si falta alguno de esos permisos o no hay una aplicación telefónica capaz, SHALL ofrecer el marcador después de la confirmación verbal.

#### Scenario: Permiso denegado
- **WHEN** Android deniega el permiso requerido para llamar
- **THEN** la aplicación no intenta iniciar la llamada directamente e informa que abrirá el marcador después de confirmar

#### Scenario: Reanudar al terminar la llamada
- **WHEN** una llamada directa iniciada por MotoVoice termina o se rechaza
- **THEN** la sesión de voz permanece activa, espera a que Android notifique el estado inactivo y reinicia la detección local de la frase de activación sin exigir que el usuario vuelva a tocar Iniciar

#### Scenario: Permiso de estado del teléfono denegado
- **WHEN** el usuario no concede el permiso para detectar el estado de la llamada
- **THEN** MotoVoice no inicia una llamada directa que no pueda supervisar y ofrece abrir el marcador
