# Spec Delta

## Purpose

Permite preparar el uso de MotoVoice AI para conducción, revisar permisos y conocer el estado de la ruta de audio estándar expuesta por Android.

## ADDED Requirements

### Requirement: Estado de audio Bluetooth
La aplicación SHALL mostrar y anunciar el estado de conexión/ruta de audio Bluetooth que Android exponga, y SHALL funcionar también con el audio integrado del teléfono.

#### Scenario: Auricular con audio disponible
- **WHEN** Android informa un dispositivo Bluetooth disponible como ruta de comunicación o reproducción
- **THEN** la aplicación muestra el estado observable y usa la ruta seleccionada por el sistema para entrada/salida de voz cuando sea posible

#### Scenario: Dispositivo no expone micrófono
- **WHEN** el accesorio conectado solo ofrece audio de salida o Android no permite seleccionar su micrófono
- **THEN** la aplicación informa la limitación y conserva la ruta de entrada disponible del teléfono

#### Scenario: Sin dispositivo externo
- **WHEN** no hay un dispositivo Bluetooth disponible
- **THEN** la aplicación permite continuar con el micrófono y audio del teléfono

### Requirement: Permisos mínimos y comprensibles
La aplicación SHALL explicar la finalidad de cada permiso antes de solicitarlo y SHALL solicitar acceso a contactos solo al invocar una función que dependa de ellos.

#### Scenario: Contactos no autorizados
- **WHEN** el usuario solicita llamar o preparar un mensaje y no ha autorizado contactos
- **THEN** la aplicación solicita el permiso contextual y no consulta la agenda antes de concederlo

#### Scenario: Permiso opcional denegado
- **WHEN** el usuario deniega un permiso de una capacidad no usada
- **THEN** la capacidad dependiente queda desactivada y las demás funciones permitidas siguen disponibles

### Requirement: Modo conducción seguro
La aplicación SHALL ofrecer una interfaz oscura con estado legible de la sesión, controles grandes de iniciar/detener y configuración fuera de la sesión activa, y SHALL priorizar respuestas de voz breves durante conducción.

#### Scenario: Sesión activa
- **WHEN** el modo conducción está activo
- **THEN** la pantalla muestra claramente escucha/estado y permite detener la sesión sin navegar por configuraciones

#### Scenario: Acceso a configuración durante sesión
- **WHEN** el usuario solicita abrir configuración mientras la sesión está activa
- **THEN** la aplicación primero detiene o suspende la captura y avisa que la configuración requiere atención visual fuera de conducción
