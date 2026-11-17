# Entrenamiento de intenciones MotoVoice

Esta carpeta contiene un dataset balanceado y un entrenamiento reproducible de una RNN LSTM. El modelo recibe texto transcrito por Android SpeechRecognizer y predice una intención; no procesa audio.

## Contenido

- `motovoice_dataset.csv`: 325 frases, 25 por intención; UTF-8 con encabezados `text,intent`.
- `prepare_dataset.py`: reconstruye el CSV a partir del original de la raíz, elimina duplicados exactos y agrega las paráfrasis revisadas.
- `train_rnn.py`: divide los datos de forma estratificada, entrena una LSTM, muestra reporte y matriz de confusión, guarda el modelo Keras/TFLite y metadatos, y copia automáticamente el modelo y tokenizer a `app/src/main/assets/`.
- `requirements.txt`: dependencias del entrenamiento.

## Preparar y entrenar

Este equipo usa Python 3.13. TensorFlow 2.21 tiene paquetes para Python 3.13 en Windows. Instala las dependencias dentro del entorno virtual antes de entrenar:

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

El resultado se guarda en `entrenamiento/artifacts/`.

## Uso responsable de las etiquetas

El CSV clasifica la intención, no extrae contactos, destinos, mensajes ni parámetros. Esas entidades deben procesarse por separado. `CALL_CONTACT` y `SEND_WHATSAPP` nunca deben ejecutar una acción sin los permisos, destinatario y confirmaciones explícitas existentes en MotoVoice. `NAVIGATION`, `BATTERY` y `TIME` están incluidas como intenciones candidatas, pero la app debe responder que aún no están disponibles hasta implementar sus acciones.

`CANCEL` depende del estado conversacional: una frase como “no” solo cancela si hay una acción pendiente; el modelo de intención no debe cancelar ni alterar una acción fuera de ese estado. `UNKNOWN` representa solicitudes fuera de las intenciones cubiertas y necesita ejemplos variados de frases reales.

## Límite actual de la evaluación

Los datos son frases redactadas, no grabaciones ni transcripciones reales de usuarios en una motocicleta. El split estratificado aleatorio sirve como primera comprobación, pero frases similares pueden quedar a ambos lados y dar una estimación optimista. Antes de considerar confiable el modelo, agrega un conjunto de evaluación aparte con frases nuevas, distintas personas, ruido y errores del reconocimiento de voz. No uses el resultado de prueba para elegir hiperparámetros repetidamente.
