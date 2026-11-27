# MotoVoice AI

Guía sencilla del proyecto MotoVoice AI. Es una aplicación Android en etapa **MVP (versión inicial funcional)** que permite usar algunas funciones del teléfono con la voz durante una sesión que la persona inicia manualmente.

## 1. ¿Qué problema busca resolver?

Al conducir una motocicleta, mirar o tocar el celular para cambiar música, llamar o redactar un mensaje puede distraer al conductor y aumentar el riesgo de accidente. MotoVoice busca reducir la necesidad de manipular la pantalla: la persona inicia una sesión antes de conducir, dice una frase de activación y solicita una acción con la voz. La aplicación responde hablando y pide confirmación antes de acciones sensibles.

Está dirigido principalmente a motociclistas que quieren controlar funciones básicas del teléfono mediante voz, con auriculares o un intercomunicador que Android reconozca. Es una ayuda de interacción, **no garantiza evitar accidentes** ni sustituye la atención al camino. No debe usarse ninguna función que exija mirar o tocar la pantalla mientras se conduce.

## 2. Qué incluye

- Sesión de voz iniciada y detenida por la persona; frases configurables “Hola Moto” y “Oye Moto”.
- Clasificación local de comandos para música, llamada, WhatsApp, hora, batería, navegación y solicitudes no reconocidas. Navegación todavía informa que no está disponible.
- Controles multimedia estándar de Android: reproducir, pausar, pista siguiente/anterior y volumen.
- Búsqueda local de contactos y flujo de llamada con confirmación hablada. Puede ofrecer abrir el marcador si no puede iniciar la llamada directamente.
- Preparación de un borrador de WhatsApp con confirmaciones. El usuario revisa y pulsa **Enviar** en WhatsApp; MotoVoice no lo presenta como enviado antes de eso.
- Apodos para contactos, guardados localmente.

La frase de activación se detecta con Vosk local. El texto del comando posterior lo transcribe el servicio de reconocimiento de voz disponible en Android, que puede depender de Internet. El modelo de intenciones **recibe texto, no audio**.

## 3. Tecnologías y requisitos

### Aplicación Android

- Kotlin 2.2.21, Android Gradle Plugin 8.13.2, Gradle 8.14 y Jetpack Compose BOM 2025.10.00.
- Android SDK de compilación 36; Android 8.0 (API 26) como mínimo; destino API 36.
- JDK 21 para compilar el proyecto (el bytecode de la app apunta a Java 17).
- TensorFlow Lite / LiteRT 2.1.0 para ejecutar el clasificador en el dispositivo; Vosk Android 0.3.47 para la frase de activación.
- AndroidX Activity Compose 1.10.1, Core KTX 1.17.0 y DataStore Preferences 1.3.0.
- No hay servidor ni base de datos remota configurada. Las preferencias se guardan localmente y contactos se consultan en la agenda del teléfono.

### Entrenamiento de la IA

La IA de clasificación fue entrenada por el propio proyecto, con el script `entrenamiento/train_rnn.py` y frases en español etiquetadas en CSV. No es un servicio de IA remoto ni un modelo que entienda audio directamente. La implementación asistida por IA se organizó mediante especificaciones dirigidas por IA con OpenSpec; estas especificaciones describen requisitos y tareas, mientras que el código y entrenamiento concretos están en los archivos del repositorio.

Dependencias Python (versiones permitidas por `entrenamiento/requirements.txt`): Python 3.13 recomendado para Windows, NumPy >=2.0,<2.2, scikit-learn >=1.4,<2.0 y TensorFlow >=2.21,<2.22. La dependencia real de Python queda determinada por los rangos y el entorno instalado.

## 4. Cómo se entrena el clasificador

1. **Datos:** `entrenamiento/motovoice_dataset.csv` contiene 325 frases redactadas, 25 por cada una de 13 intenciones. Cada fila tiene `text` (frase) e `intent` (etiqueta como `PLAY_MUSIC` o `CALL_CONTACT`). `prepare_dataset.py` limpia duplicados y puede reconstruir el archivo a partir del CSV de la raíz más paráfrasis añadidas.
2. **Normalización:** el script pasa el texto a minúsculas, quita tildes y puntuación y normaliza espacios. Así, por ejemplo, diferencias de mayúsculas o tildes no crean palabras separadas.
3. **Separación:** se usa una semilla fija (42) y partición estratificada: 60% entrenamiento, 20% validación y 20% prueba. Estratificada significa que intenta mantener ejemplos de cada intención en las tres partes.
4. **Tokenización:** `TextVectorization` construye un vocabulario solo con los textos de entrenamiento y convierte palabras en números. Cada frase se rellena o recorta hasta una longitud fija, de máximo 32 palabras.
5. **Red neuronal:** una capa **Embedding** representa cada palabra con un vector de 48 números; una **LSTM** (Long Short-Term Memory, memoria de corto y largo plazo) procesa el orden de las palabras para aprender contexto; una capa densa de 32 unidades combina la información y una capa **Softmax** produce una probabilidad para cada intención. Dropout reduce la dependencia excesiva de ejemplos particulares.
6. **Aprendizaje:** Adam ajusta los pesos para reducir el error de clasificación (entropía cruzada). El entrenamiento admite hasta 60 épocas, lotes de 16 y detención temprana si la pérdida de validación deja de mejorar por 8 épocas. Se conserva el mejor modelo según validación.
7. **Evaluación y exportación:** se imprime un reporte por intención y una matriz de confusión en el conjunto de prueba. Se guardan el modelo Keras, modelo TensorFlow Lite y metadatos (etiquetas, vocabulario, longitud, umbral 0.70 y resultados); el modelo y metadatos se copian también a los recursos Android.

En Android, el texto reconocido se normaliza igual, se convierte a IDs usando ese vocabulario y se ejecuta en el teléfono. Si la confianza es menor al umbral configurado, se solicita repetir o se usa el manejo alternativo existente. **El 0.70 es un umbral operativo, no significa que la precisión global sea 70%.**

### Significado de RNN y límites de evaluación

**RNN** significa *Recurrent Neural Network* (red neuronal recurrente): una red que procesa una secuencia elemento por elemento y conserva información previa. **LSTM** es un tipo de RNN diseñado para retener información útil de partes anteriores de la secuencia. Aquí esa secuencia son palabras, no muestras de sonido.

Las frases del CSV son escritas, no grabaciones reales ni conversaciones recogidas en carretera. Frases parecidas pueden caer a ambos lados de la partición aleatoria, por lo que el resultado de prueba puede ser optimista. Para medir mejor hace falta una evaluación aparte con frases nuevas, distintas personas, ruido y errores de transcripción. El clasificador reconoce la intención, no extrae por sí solo el nombre del contacto o el texto del mensaje.

## 5. Instalación y ejecución local

### Preparar Android

1. Instala Android Studio con Android SDK 36 y JDK 21; conecta un teléfono con depuración USB o inicia un emulador.
2. Desde PowerShell, en la carpeta raíz del proyecto, compila:

   ```powershell
   .\gradlew.bat assembleDebug
   ```

3. Instala el APK `app\build\outputs\apk\debug\app-debug.apk` desde Android Studio o con un dispositivo conectado:

   ```powershell
   .\gradlew.bat installDebug
   ```

No hay guía de despliegue a tienda: esta entrega produce una compilación de depuración.

### Entrenar el modelo de nuevo (opcional)

```powershell
cd entrenamiento
py -3.13 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
pip install -r requirements.txt
python prepare_dataset.py
python train_rnn.py
```

Si ya tienes activo el entorno virtual, omite su creación y activación. `train_rnn.py` actualiza `entrenamiento/artifacts/` y los recursos de la app bajo `app/src/main/assets/`.

### Permisos

La app solicita según la función: micrófono para escuchar; notificaciones para el aviso persistente; contactos para buscar personas; llamada y estado del teléfono para llamar directamente y reanudar la escucha tras colgar. Algunas funciones pueden seguir ofreciendo alternativas si se deniega un permiso. El acceso de **Accesibilidad** de Android es necesario para el flujo asistido de WhatsApp y se activa desde Ajustes si la app lo solicita. La primera descarga del modelo español Vosk (aprox. 39 MB) requiere Internet. El almacenamiento de contactos y apodos es local; `READ_PHONE_STATE` observa el estado de llamada para pausar/reanudar escucha y no lee el contenido de la llamada.

## 6. Uso básico

1. Abre MotoVoice AI, revisa y concede los permisos que quieras usar y ajusta los apodos/frases de activación si hace falta.
2. Antes de conducir, toca el botón central para iniciar la sesión. Espera el estado de escucha y la descarga inicial de Vosk si corresponde.
3. Di **“Hola Moto”** u **“Oye Moto”**; espera la pausa y luego di el comando. Ejemplos: “reproduce música”, “siguiente canción”, “llama a Ana”, “quiero enviar un mensaje por WhatsApp” o “dime la hora”.
4. Responde “sí” solo después de oír y revisar la confirmación de destinatario/acción. Di “no” o “cancelar” para cancelar un flujo pendiente.
5. Para WhatsApp, dicta el destinatario y mensaje, confirma el borrador y revísalo en WhatsApp antes de tocar Enviar.
6. Para terminar, toca **Detener** en la notificación persistente o en la app.

El reconocimiento del comando lo proporciona Android y puede requerir conexión o un paquete de español sin conexión. En segundo plano algunos fabricantes limitan servicios; la notificación no puede garantizar escucha indefinida.

## 7. Estructura del proyecto

```text
app/src/main/java/com/motovoice/ai/   Código Android Kotlin
app/src/main/assets/                  Modelo TFLite y vocabulario/etiquetas
app/src/main/res/                     Textos, tema y configuración de accesibilidad
app/src/main/AndroidManifest.xml      Actividad, servicios y permisos
entrenamiento/                        Dataset, preparación, entrenamiento y artefactos
docs/                                 Matriz/registro de compatibilidad
openspec/changes/motovoice-ai-mvp/    Propuesta, diseño, requisitos y tareas del MVP
gradle/                               Wrapper Gradle
```

Módulos principales: `MainActivity` interfaz y permisos; `VoiceCaptureService` sesión de escucha y enrutamiento; `VoskWakeWordEngine` frase de activación; `IntentClassifier` inferencia local; `SecurityManager` confirmaciones/cancelación; `ContactsManager` contactos; `CallManager` llamadas; `MusicManager` controles multimedia; `WhatsAppManager` borradores; `SettingsRepository` preferencias; `PhoneCallStateMonitor` estado de llamada; `BluetoothAudioManager` rutas de audio.

## 8. Pruebas y problemas frecuentes

No hay una suite automatizada de pruebas indicada en el proyecto. Las tareas de OpenSpec y la matriz de compatibilidad registran verificaciones manuales; la validación disponible se hizo en un emulador Android 16 (API 36). No se validaron micrófonos de motocicleta, accesorios Bluetooth físicos ni modelos concretos como Q58 Max. Los recorridos reales de llamada y WhatsApp deben comprobarse con teléfono y cuentas de prueba.

Comandos básicos de compilación:

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat installDebug
```

| Problema | Qué revisar |
| --- | --- |
| Gradle no compila o no encuentra Java | Instala JDK 21, Android SDK 36 y vuelve a abrir terminal/Android Studio. |
| No se oye o no inicia escucha | Concede micrófono y notificaciones; inicia la sesión desde la app visible. Comprueba que Android tenga reconocimiento español disponible. |
| No detecta “Hola Moto” | Comprueba conexión durante la descarga inicial de Vosk y revisa las frases configuradas. Luego la detección funciona localmente. |
| Reconocimiento indica error de red | El reconocedor de comandos de Android puede requerir Internet; instala/activa el paquete de español sin conexión si el dispositivo lo permite. |
| No llama al contacto | Concede contactos, llamada y estado del teléfono; revisa que el nombre/apodo y número sean correctos. El marcador es alternativa. |
| WhatsApp no prepara el borrador | Habilita el servicio de accesibilidad de MotoVoice en Ajustes y verifica que WhatsApp esté instalado y el número sea válido. |
| Bluetooth/intercomunicador no enruta voz | Revisa los dispositivos de audio que Android muestra y la ruta elegida por el sistema. La compatibilidad depende del teléfono/accesorio y no está certificada físicamente. |

## 9. Estado, pendientes e historial

Versión configurada: **0.1.0**, MVP. La música está implementada para controles estándar; la integración sigue rutas Bluetooth que expone Android, pero falta validación física amplia. La matriz solo confirma arranque y escucha en un emulador Android 16.

Pendientes principales: ampliar pruebas en teléfonos y accesorios reales; validar recorridos completos de llamadas y WhatsApp y sus permisos en dispositivos físicos; reunir datos de evaluación nuevos y representativos; mejorar o implementar navegación GPS, control de llamadas entrantes, selección de playlists, lectura de notificaciones y conversación general con IA. Revisa las tareas marcadas pendientes en `openspec/changes/motovoice-ai-mvp/tasks.md`.

### Changelog

- **0.1.0:** MVP Android con sesión de voz, activación local con Vosk, clasificación local de intenciones LSTM/TFLite, controles multimedia, búsqueda de contactos, llamadas con confirmación y preparación guiada de borradores WhatsApp.

## Documentos relacionados

- [Guía del entrenamiento](entrenamiento/README.md)
- [Registro de compatibilidad](docs/compatibility-matrix.md)
- [Diseño y requisitos OpenSpec](openspec/changes/motovoice-ai-mvp/README.md)
