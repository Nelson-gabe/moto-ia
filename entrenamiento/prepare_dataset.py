import csv
import random
import re
import unicodedata
from pathlib import Path

source = Path(__file__).resolve().parents[1] / "motovoice_dataset.csv"
target = Path(__file__).resolve().parent / "motovoice_dataset.csv"
SEED = 42
MAX_PHRASES_PER_INTENT = 40
additions = {
    "PLAY_MUSIC": ["reproduce algo de música", "quiero poner música", "pon una canción para escuchar", "arranca la música", "pon a sonar una canción", "pon música", "reproducir música", "quiero oír música", "inicia una canción"],
    "PAUSE_MUSIC": ["pausa lo que estoy escuchando", "detén la canción que suena", "quiero poner la música en pausa", "para la reproducción ahora", "deja de sonar la canción", "pausar música", "pausar la música", "pausa música", "detener música", "detener la música", "parar música", "parar la música", "pausa la canción", "detén la música", "para la música", "pausa lo que suena", "detén el audio", "pon la música en pausa", "deja de reproducir música", "para lo que está sonando"],
    "NEXT_SONG": ["pon la próxima canción", "quiero pasar al siguiente tema", "salta a la próxima pista", "avanza a otra canción", "cambia al tema que sigue", "siguiente canción", "pasa la canción", "salta esta canción", "pon la siguiente canción"],
    "PREVIOUS_SONG": ["pon la pista que sonaba antes", "regresa al tema previo", "vuelve a la canción que estaba antes", "retrocede a la pista anterior", "quiero escuchar el tema previo", "vuelve a la pista que iba antes", "canción anterior", "vuelve a la canción anterior", "pon la canción anterior"],
    "VOLUME_UP": ["dale más duro al volumen", "sube un poco el sonido", "quiero subir el audio", "haz que se escuche más alto", "aumenta un poco la música", "sube el volumen", "aumenta el volumen", "más volumen", "sube el audio"],
    "VOLUME_DOWN": ["bájale un poco al sonido", "quiero bajar el audio", "haz que se escuche más suave", "disminuye un poco la música", "pon el sonido más bajito", "baja el volumen", "disminuye el volumen", "menos volumen", "baja el audio"],
    "CALL_CONTACT": ["quiero marcarle a Daniel", "haz una llamada con Juan", "llama por teléfono a mi mamá", "comunícame por teléfono con mi hermano", "necesito llamar a un contacto"],
    "SEND_WHATSAPP": ["quiero mandar un WhatsApp a Juan", "escribe un mensaje de WhatsApp", "envíale un mensaje a mi mamá por WhatsApp", "prepara un WhatsApp para Daniel", "quiero comunicarme por WhatsApp con un contacto"],
    "NAVIGATION": ["guíame hasta mi casa", "traza una ruta hasta Bogotá", "busca cómo llegar al trabajo", "necesito navegación hasta el centro", "llévame a la gasolinera más cercana"],
    "BATTERY": ["dime cuánta batería le queda a mi celular", "consulta la carga del teléfono", "mi celular tiene cuánta batería", "quiero revisar el porcentaje de carga", "cuánto porcentaje tiene mi teléfono"],
    "TIME": ["dime qué hora marca ahora", "me puedes decir la hora actual", "consulta la hora por favor", "qué hora es en este instante", "quiero conocer qué hora es"],
    "CANCEL": ["cancela lo que te pedí", "mejor cancela la solicitud", "no continúes con eso", "detén lo que ibas a hacer", "quiero detener esta acción"],
    "UNKNOWN": ["ponme las noticias de hoy", "ayúdame con una receta de pasta", "cuál es el clima de hoy", "busca información sobre los planetas", "recuérdame una película para ver"],
}

with source.open(encoding="utf-8-sig", newline="") as f:
    rows = list(csv.DictReader(f))

# Clean whitespace, accents intact; exact duplicates are removed per intent.
cleaned = []
seen = set()
for row in rows:
    text = " ".join(row["text"].strip().split())
    intent = row["intent"].strip().upper()
    key = (" ".join(text.casefold().split()), intent)
    if text and intent and key not in seen:
        cleaned.append({"text": text, "intent": intent})
        seen.add(key)

for intent, phrases in additions.items():
    for text in phrases:
        key = (" ".join(text.casefold().split()), intent)
        if key not in seen:
            cleaned.append({"text": text, "intent": intent})
            seen.add(key)

# Collapse the synthetic "por favor" / "ahora" expansions that inflated the old
# dataset and leaked near-identical phrases across random train/test splits.
grouped = {}
for row in cleaned:
    folded = unicodedata.normalize("NFD", row["text"].casefold())
    folded = "".join(character for character in folded if unicodedata.category(character) != "Mn")
    phrase_tokens = re.sub(r"[^\w\s]", " ", folded).split()
    tokens = [token for token in phrase_tokens if token not in {"por", "favor", "ahora"}]
    group = (row["intent"], " ".join(tokens))
    score = (
        sum(token in {"por", "favor", "ahora"} for token in phrase_tokens),
        len(phrase_tokens),
        row["text"].casefold(),
    )
    if group not in grouped or score < grouped[group][0]:
        grouped[group] = (score, row)

by_intent = {}
for (intent, _), (_, row) in grouped.items():
    by_intent.setdefault(intent, []).append(row)

cleaned = []
rng = random.Random(SEED)
for intent, rows_for_intent in sorted(by_intent.items()):
    rows_for_intent.sort(key=lambda row: row["text"].casefold())
    if len(rows_for_intent) > MAX_PHRASES_PER_INTENT:
        rows_for_intent = sorted(rng.sample(rows_for_intent, MAX_PHRASES_PER_INTENT), key=lambda row: row["text"].casefold())
    cleaned.extend(rows_for_intent)

cleaned.sort(key=lambda row: (row["intent"], row["text"].casefold()))
with target.open("w", encoding="utf-8-sig", newline="") as f:
    writer = csv.DictWriter(f, fieldnames=["text", "intent"])
    writer.writeheader()
    writer.writerows(cleaned)
print(f"Guardado {target}: {len(cleaned)} frases, {len(set(r['intent'] for r in cleaned))} intenciones")
for intent in sorted(set(r["intent"] for r in cleaned)):
    print(intent, sum(r["intent"] == intent for r in cleaned))
