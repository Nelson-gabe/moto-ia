# MotoVoice AI

Aplicación Android nativa para iniciar una sesión de voz de conducción y controlar acciones básicas del teléfono. El proyecto está en etapa MVP y prioriza permisos explícitos, respuestas breves y resultados honestos.

## Requisitos

- Android 8.0 (API 26) o posterior.
- Voz TTS en español configurada en el teléfono. El reconocedor de comandos de Android depende del motor disponible en el dispositivo.
- Para instalar desde el código: Android SDK y JDK 21.
- La sesión de voz requiere permiso de micrófono y notificaciones. Contactos, llamadas directas y estado del teléfono se explican y solicitan al abrir la app; el estado del teléfono permite volver a escuchar automáticamente al terminar una llamada. Si se deniegan, otras funciones como música siguen disponibles y las llamadas ofrecen el marcador.

## Instalar y ejecutar

1. Conecta un teléfono Android con depuración USB activada, o inicia un emulador.
2. Desde la raíz del proyecto ejecuta en Windows:

   ```powershell
   .\gradlew.bat assembleDebug
   ```

3. Instala `app\build\outputs\apk\debug\app-debug.apk` en el teléfono.
4. Abre **MotoVoice AI** y concede los permisos de contactos, llamadas directas y **Estado del teléfono** cuando se soliciten. Este último solo permite detectar que una llamada empezó/terminó y reactivar la escucha; no lee números ni contenido. Después concede micrófono y notificaciones y toca el botón central antes de conducir.
5. En el primer inicio de la sesión, MotoVoice descarga el modelo local de español de Vosk (39 MB). Se requiere Internet solo para esa descarga.
6. Cuando el estado indique las frases de activación, di **“Hola Moto”** u **“Oye Moto”** y, después de la pausa de activación, pronuncia el comando. Puedes editar las dos frases en **Ajustes** antes de iniciar la sesión.
7. La notificación persistente indica que la sesión está activa y permite detenerla. Para acabar la sesión, toca **Detener** en la notificación o el botón central cuando la app esté visible.

## Acciones del MVP

Los comandos se clasifican con una LSTM pequeña que corre localmente en el teléfono. Si la confianza es baja, MotoVoice pide repetir. La clasificación no reemplaza las confirmaciones para llamadas y WhatsApp.

- **Música:** “reproduce música”, “pausa la música”, “siguiente canción”, “canción anterior”, “sube el volumen” y “baja el volumen”. Reproduce, pausa y cambio de pista se entregan al control multimedia del sistema. Para playlists o búsquedas, MotoVoice informa que esa selección todavía no está disponible.
- **Llamada:** “llama a [nombre]”. MotoVoice busca el contacto localmente, repite el nombre y exige un “sí” hablado. Con permisos de llamadas y estado del teléfono disponibles, entrega la llamada a Android, suspende la captura de voz durante la conversación y reactiva “Hola Moto” u “Oye Moto” al colgar o rechazar. Si falta permiso o capacidad, la notificación ofrece **Abrir marcador** para continuar allí.
- **WhatsApp:** “envía un WhatsApp a [nombre]”, dicta el mensaje y escucha el texto completo antes de pedir un “sí” explícito. Puedes pedir cambiar el mensaje o destinatario; MotoVoice vuelve a leer la propuesta antes de confirmarla. El borrador se prepara con el enlace público Click to Chat. Toca **Continuar en WhatsApp**, revisa el texto y pulsa **Enviar** dentro de WhatsApp. MotoVoice nunca afirma que el mensaje se envió por abrir el enlace.
- **Cancelar:** di “cancelar” o “no” durante un flujo pendiente. Si la respuesta no se entiende, la acción sensible no se ejecuta.
- **Hora y batería:** MotoVoice puede decir la hora local y el nivel de batería. La navegación GPS aún no está disponible.

Los contactos se leen localmente. En **Ajustes → Apodos de contactos**, escribe el apodo y selecciona la persona y el número desde la lista; la asociación se guarda con el identificador y número exactos para evitar confundir nombres duplicados o con emojis.

## Voz y funcionamiento en segundo plano

La sesión comienza únicamente después de tocar el botón en la app visible. Mientras espera la frase de activación, MotoVoice usa Vosk local con una gramática limitada a las dos frases configuradas y captura mediante `AudioRecord`; no reinicia `SpeechRecognizer` continuamente ni solicita su foco de audio durante esa espera. La primera descarga del modelo requiere Internet; luego la detección de activación funciona localmente. Tras la activación, el reconocimiento del comando lo realiza el servicio de voz que Android tenga disponible y ese servicio puede tomar el foco de audio o depender de Internet. La app espera una pausa entre la frase y el comando.

Android permite que el fabricante limite o cierre el servicio en segundo plano. La notificación ayuda a ver y detener la sesión, pero no puede garantizar que el teléfono la mantenga indefinidamente. Si el reconocimiento falla, MotoVoice muestra el error y requiere volver a iniciar la sesión.

## Bluetooth y compatibilidad

MotoVoice observa las entradas y salidas de audio estándar que Android reporta y utiliza la ruta elegida por el sistema. A2DP suele ser salida de música; SCO o BLE Headset puede exponer entrada y salida de voz. La disponibilidad depende del teléfono, Android y el accesorio. La app no requiere un intercomunicador de marca específica.

### Avance: música e intercomunicador

La implementación de música está completa al 100% en la app para los controles previstos en este MVP: reproducir, pausar, canción siguiente/anterior y subir/bajar volumen. Las órdenes multimedia se envían a Android para que las gestione la sesión de reproducción activa; las búsquedas y playlists quedan fuera del alcance actual.

La integración genérica con intercomunicadores Bluetooth también está implementada en la app: MotoVoice observa las rutas de entrada y salida que Android expone y utiliza la ruta seleccionada por el sistema para el micrófono y el audio. No fuerza un perfil ni configura directamente un accesorio. Por eso, el 100% describe la implementación del software para perfiles Bluetooth estándar; la compatibilidad de cada teléfono e intercomunicador requiere validación física y no se considera certificada hasta probarla.

La prueba de esta entrega se realizó en un emulador Android 16, sin auricular ni intercomunicador físico. Por tanto, **Q58 Max y otros modelos aún no están certificados**. Prueba micrófono, voz de respuesta y música con cada combinación real de teléfono y accesorio antes de usarla en carretera.

## Funciones fuera de este MVP

No se inicia el micrófono automáticamente al arrancar el teléfono ni después de que Android termine el servicio. La palabra de activación solo está disponible durante una sesión iniciada por el usuario en la app y mantenida por su servicio de primer plano. Tampoco están implementados el control de llamadas entrantes, navegación GPS, lectura de notificaciones, conversación con IA, selección de playlists ni envío automático de WhatsApp. Para seguridad, ninguna función debe exigir mirar o tocar la pantalla mientras la motocicleta está en movimiento.
