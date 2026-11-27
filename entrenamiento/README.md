# Entrenamiento del clasificador MotoVoice

Esta carpeta contiene los datos y el programa para entrenar la red neuronal que clasifica comandos escritos. El modelo recibe la transcripción de voz producida por Android; **no recibe ni reconoce audio**.

## Archivos

- `motovoice_dataset.csv`: frases en español, distribuidas en 13 intenciones. Columnas: `text,intent`.
- `prepare_dataset.py`: toma el CSV de la raíz, elimina duplicados, colapsa variaciones artificiales que solo agregaban “por favor/ahora”, limita clases sobrerrepresentadas y agrega expresiones cotidianas revisadas.
- `train_rnn.py`: prepara, entrena y evalúa la LSTM, guarda los artefactos y copia el modelo y metadatos a los recursos de Android.
- `requirements.txt`: dependencias de Python.
- `artifacts/`: modelo Keras, modelo TensorFlow Lite y metadatos generados por el entrenamiento.

## Preparar y entrenar en Windows

Requiere Python 3.13 recomendado, instalado y disponible como `py -3.13`.

```powershell
cd entrenamiento
py -3.13 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
pip install -r requirements.txt
python prepare_dataset.py
python train_rnn.py
```

Si ya tienes `(.venv)` activo, no crees otro entorno: ejecuta `python -m pip install -r requirements.txt` y luego `python train_rnn.py`.

El entrenamiento usa una semilla fija (42), separa los ejemplos en 60% entrenamiento, 20% validación y 20% prueba mediante partición estratificada por grupos de frases equivalentes. Así, las variantes que solo agregan “por favor” o “ahora” no quedan repartidas entre entrenamiento y prueba. Admite hasta 60 épocas con lotes de 16 y detención temprana. La salida incluye un reporte por intención y una matriz de confusión. Al terminar, el clasificador TFLite y su vocabulario se copian a `../app/src/main/assets/` para que la app use el nuevo modelo.

## Cómo funciona la red

RNN significa *Recurrent Neural Network* (red neuronal recurrente): procesa elementos de una secuencia en orden. Este proyecto usa una LSTM (*Long Short-Term Memory*), un tipo de RNN que puede conservar contexto de palabras anteriores. La capa Embedding convierte palabras en vectores numéricos; la LSTM procesa el orden; las capas densas producen puntuaciones para las etiquetas y Softmax las convierte en probabilidades. Se elige la intención más probable. Si la confianza es inferior a 0.70, la app trata el resultado como incierto.

Las intenciones describen acciones (por ejemplo, `PLAY_MUSIC`, `CALL_CONTACT`, `SEND_WHATSAPP`, `CANCEL`, `UNKNOWN`). No identifican por sí mismas al contacto, extraen el mensaje ni autorizan ejecutar una acción. Para llamadas y WhatsApp siguen siendo necesarias las confirmaciones explícitas de la aplicación.

## Límites de evaluación

Los ejemplos son frases redactadas, no grabaciones ni transcripciones reales de motociclistas. La evaluación agrupada evita una fuga común, pero aun así el resultado debe comprobarse con transcripciones reales del teléfono, voces nuevas, ruido y errores típicos del reconocimiento de voz. El conjunto de prueba no debe usarse repetidamente para elegir ajustes.

`NAVIGATION`, `BATTERY` y `TIME` existen como etiquetas; la app contesta hora y batería, pero indica que navegación no está disponible todavía. Consulta el [README general](../README.md) para instalación de Android, permisos, uso y estructura del proyecto.
