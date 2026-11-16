# Spec Delta

## Purpose

Permite controlar reproducción multimedia desde comandos hablados usando los controles estándar publicados por el reproductor activo, sin depender de una marca de audífonos o servicio musical.

## ADDED Requirements

### Requirement: Controles de transporte multimedia
La aplicación SHALL enviar acciones estándar de reproducir, pausar, siguiente y anterior al reproductor activo cuando Android lo exponga, y SHALL informar si no hay sesión controlable.

#### Scenario: Reproductor activo compatible
- **WHEN** el usuario solicita pausar o avanzar y Android expone una sesión multimedia activa que acepta esa acción
- **THEN** la aplicación envía la acción y confirma el resultado mediante voz

#### Scenario: Sin sesión controlable
- **WHEN** el usuario solicita una acción multimedia y no existe una sesión activa controlable
- **THEN** la aplicación informa brevemente que no puede controlar un reproductor disponible

### Requirement: Ajuste de volumen
La aplicación SHALL ajustar el volumen multimedia mediante controles del sistema dentro de los límites vigentes.

#### Scenario: Volumen solicitado
- **WHEN** el usuario pide subir o bajar el volumen
- **THEN** la aplicación cambia el volumen multimedia en un paso seguro y confirma la acción

### Requirement: Selección de música no compatible
La aplicación SHALL tratar solicitudes de playlists, artistas o estados de ánimo como no garantizadas y SHALL informar cuando no pueda iniciar esa selección mediante una interfaz pública disponible.

#### Scenario: Solicitud de playlist
- **WHEN** el usuario pide una playlist o música por estado de ánimo y el reproductor no expone una búsqueda/selección pública compatible
- **THEN** la aplicación no simula el inicio de la playlist y explica que puede controlar la reproducción básica disponible
