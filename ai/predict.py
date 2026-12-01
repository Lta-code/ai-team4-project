import argparse
import json
import re
from functools import cache
from pathlib import Path
from threading import Lock

import torch
from torch import nn
from transformers import AutoConfig, AutoModel, AutoTokenizer

from chatbot_filters import extract_filters


DEFAULT_MODEL_DIR = Path(__file__).resolve().parent / "artifacts" / "phobert_intent_ner_8epoch"
MODEL_VERSION = "phobert-joint-v1"
TOKEN_PATTERN = re.compile(r"\w+|[^\w\s]")


class PhoBERTJointModel(nn.Module):
    

    def __init__(self, encoder, num_intents: int, num_ner_tags: int):
        super().__init__()
        self.encoder = encoder
        hidden_size = encoder.config.hidden_size
        self.dropout = nn.Dropout(0.1)
        self.intent_head = nn.Linear(hidden_size, num_intents)
        self.ner_head = nn.Linear(hidden_size, num_ner_tags)

    def forward(self, input_ids, attention_mask):
        hidden = self.encoder(
            input_ids=input_ids,
            attention_mask=attention_mask,
        ).last_hidden_state
        hidden = self.dropout(hidden)
        return self.intent_head(hidden[:, 0, :]), self.ner_head(hidden)


def _decode_entities(
    message: str, tokens: list[re.Match[str]], tags: list[str]
) -> list[dict[str, str]]:
    entities = []
    index = 0
    while index < len(tags):
        prefix, _, entity_type = tags[index].partition("-")
        if prefix != "B" or entity_type not in {"PRODUCT", "COLOR"}:
            index += 1
            continue

        start = tokens[index].start()
        index += 1
        while index < len(tags) and tags[index] == f"I-{entity_type}":
            index += 1

        end = tokens[index - 1].end()
        entities.append({"type": entity_type, "text": message[start:end]})

    return entities


class PhoBERTPredictor:
    def __init__(self, model_dir: str | Path = DEFAULT_MODEL_DIR):
        model_dir = Path(model_dir)
        checkpoint_path = model_dir / "joint_model.pt"
        if not checkpoint_path.is_file():
            raise FileNotFoundError(
                f"Thiếu checkpoint {checkpoint_path}. Hãy giải nén file ZIP epoch 8 vào {model_dir}."
            )

        checkpoint = torch.load(checkpoint_path, map_location="cpu", weights_only=True)
        if checkpoint["epoch"] != 8:
            raise ValueError(f"Checkpoint là epoch {checkpoint['epoch']}. Cần checkpoint epoch 8.")

        self.max_length = checkpoint["max_length"]
        self.id2intent = {idx: label for label, idx in checkpoint["intent2id"].items()}
        self.id2ner = {idx: label for label, idx in checkpoint["ner2id"].items()}
        self.device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
        self.tokenizer = AutoTokenizer.from_pretrained(model_dir, local_files_only=True)

        config = AutoConfig.from_pretrained(model_dir, local_files_only=True)
        encoder = AutoModel.from_config(config)
        self.model = PhoBERTJointModel(encoder, len(self.id2intent), len(self.id2ner))
        self.model.load_state_dict(checkpoint["model_state_dict"], strict=True)
        self.model.to(self.device)
        self.model.eval()

    def _encode_message(
        self, message: str
    ) -> tuple[list[int], list[int], list[re.Match[str]]]:
        input_ids = [self.tokenizer.cls_token_id]
        first_subtoken_positions = []
        tokens = []

        for token in TOKEN_PATTERN.finditer(message):
            subtoken_ids = self.tokenizer.encode(token.group(), add_special_tokens=False)
            if not subtoken_ids:
                subtoken_ids = [self.tokenizer.unk_token_id]
            if len(input_ids) + len(subtoken_ids) + 1 > self.max_length:
                break

            first_subtoken_positions.append(len(input_ids))
            input_ids.extend(subtoken_ids)
            tokens.append(token)

        input_ids.append(self.tokenizer.sep_token_id)
        return input_ids, first_subtoken_positions, tokens

    @torch.inference_mode()
    def predict(self, message: str) -> dict[str, object]:
        if not message.strip():
            raise ValueError("Tin nhắn phải có nội dung.")

        ids, positions, tokens = self._encode_message(message)
        input_ids = torch.tensor([ids], dtype=torch.long, device=self.device)
        attention_mask = torch.ones_like(input_ids)
        intent_logits, ner_logits = self.model(input_ids, attention_mask)

        intent_probabilities = intent_logits[0].softmax(dim=-1)
        confidence, intent_id = intent_probabilities.max(dim=-1)
        ner_ids = ner_logits.argmax(dim=-1)[0].tolist()
        tags = [self.id2ner[ner_ids[position]] for position in positions]

        return {
            "intent": self.id2intent[intent_id.item()],
            "confidence": confidence.item(),
            "Model_version": MODEL_VERSION,
            "entities": _decode_entities(message, tokens, tags),
            "filters": extract_filters(message),
        }


_model_load_lock = Lock()


@cache
def _default_predictor() -> PhoBERTPredictor:
    return PhoBERTPredictor()


def predict(message: str) -> dict[str, object]:
    
    with _model_load_lock:
        predictor = _default_predictor()
    return predictor.predict(message)


def main() -> None:
    parser = argparse.ArgumentParser(description="Chạy thử checkpoint PhoBERT epoch 8.")
    parser.add_argument("message", help="Tin nhắn tiếng Việt đặt trong dấu ngoặc kép.")
    parser.add_argument("--model-dir", type=Path, default=DEFAULT_MODEL_DIR)
    args = parser.parse_args()

    try:
        result = PhoBERTPredictor(args.model_dir).predict(args.message)
    except (FileNotFoundError, ValueError) as error:
        parser.exit(2, f"{error}\n")

    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()