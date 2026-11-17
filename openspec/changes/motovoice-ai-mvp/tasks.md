# Tasks

## 1. Base Android y experiencia de conducción

- [x] 1.1 Crear proyecto Kotlin/Jetpack Compose, configuración de compilación y estructura modular; verificar que compile y abra la pantalla inicial en emulador.
- [x] 1.2 Implementar tema oscuro, estados de permiso/sesión/audio, botón grande de iniciar/detener y ajustes fuera de sesión; verificar visualmente en teléfono que el estado sea legible sin controles pequeños.
- [x] 1.3 Implementar almacenamiento local de preferencias y apodos con opciones para editar/eliminar; verificar persistencia tras cerrar y volver a abrir la app.

## 2. Sesión de voz y respuestas habladas

- [x] 2.1 Solicitar micrófono con explicación contextual y manejar aceptación/denegación; verificar que denegar no active el indicador de escucha.
- [x] 2.2 Implementar Foreground Service de tipo microphone iniciado desde actividad visible, notificación persistente y acción detener; verificar en pantalla bloqueada que la sesión iniciada continúe o informe su detención de forma fiel.
- [x] 2.3 Integrar reconocimiento en español y TTS del sistema con estados explícitos de disponible, escuchando, procesando y error; verificar comandos hablados y que un fallo no ejecute acciones.
- [x] 2.4 Implementar máquina de diálogo con cancelación, timeout, baja confianza y reglas de confirmación; verificar que silencio, negativa y ambigüedad nunca ejecuten una acción sensible.
- [x] 2.5 Integrar el clasificador LSTM local con tokenizer alineado al entrenamiento, umbral de confianza y rutas de acción; verificar que las acciones sensibles sigan bajo confirmación explícita.
- [x] 2.6 Añadir dos frases de activación editables, detector Vosk local con descarga inicial del modelo y transición a reconocimiento de comandos solo tras la activación; compilar la app y verificar que el código compile.

## 3. Audio Bluetooth y multimedia

- [ ] 3.1 Observar rutas/dispositivos de audio que Android expone y reflejar entrada/salida disponible; verificar con auricular Bluetooth, intercomunicador genérico y sin dispositivo externo.
- [ ] 3.2 Implementar controles multimedia estándar y volumen con confirmación hablada; verificar reproducir/pausar/siguiente/anterior con sesiones compatibles y respuesta honesta sin sesión activa.
- [x] 3.3 Documentar en la app ayuda de compatibilidad basada en perfiles/rutas detectados; verificar que no aparezcan promesas específicas para modelos no probados.

## 4. Contactos y llamadas

- [x] 4.1 Solicitar permiso de contactos al primer inicio, resolver nombres/apodos localmente y permitir seleccionar de la agenda el contacto y número exactos; compilar la app y verificar las rutas de permiso y selección.
- [ ] 4.2 Implementar llamada saliente con lectura del contacto, confirmación afirmativa explícita y alternativa de marcador cuando no se pueda llamar; verificar afirmación, negativa, cancelación, silencio y permiso denegado.
- [x] 4.3 Mantener activa la sesión tras colgar/rechazar una llamada directa y reanudar la frase de activación usando el estado de telefonía; compilar la app.
- [ ] 4.4 Verificar en un teléfono real que la escucha se reanuda después de contestar, colgar y rechazar una llamada.

## 5. Borradores WhatsApp

- [ ] 5.1 Implementar diálogo de destinatario, dictado, modificación, cancelación y lectura completa del borrador; verificar que cada modificación se vuelva a leer antes de confirmar.
- [ ] 5.2 Generar enlace Click to Chat con número internacional y texto codificado; verificar casos con tildes, signos, saltos y número no válido.
- [ ] 5.3 Abrir WhatsApp desde contexto visible o publicar acción de continuación cuando Android bloquee el salto desde segundo plano; verificar que el estado diga “borrador listo” y nunca “enviado” antes de la acción del usuario dentro de WhatsApp.

## 6. Integración y entrega MVP

- [ ] 6.1 Revisar permisos, notificación persistente, estados de error y respuestas cortas en todos los flujos; verificar con recorridos manuales usando teléfono bloqueado y desbloqueado.
- [ ] 6.2 Probar en una matriz de teléfonos Android y audífonos/intercomunicadores disponibles, registrando versión, perfil y limitaciones observadas; verificar que el informe no generalice resultados a dispositivos no probados.
- [x] 6.3 Preparar instrucciones de instalación, inicio de sesión de voz, permisos, compatibilidad y limitaciones de WhatsApp; verificar que una persona pueda completar los flujos sin una explicación externa.
