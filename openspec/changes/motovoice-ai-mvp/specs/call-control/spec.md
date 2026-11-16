# Spec Delta

## Purpose

Gestiona solicitudes de llamadas salientes mediante contactos autorizados y confirmación verbal explícita antes de entregar la llamada a Android.

## ADDED Requirements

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
La aplicación SHALL solicitar y respetar el permiso requerido para iniciar una llamada y SHALL explicar el resultado si el permiso o una aplicación telefónica capaz no está disponible.

#### Scenario: Permiso denegado
- **WHEN** Android deniega el permiso requerido para llamar
- **THEN** la aplicación no intenta iniciar la llamada e informa que el permiso debe habilitarse
