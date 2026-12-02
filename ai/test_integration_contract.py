"""Focused integration contract checks; no training or model downloads."""
import json
import unittest
from pathlib import Path

import torch
from app import AnalyzeRequest
from predict import DEFAULT_MODEL_DIR, MODEL_VERSION, _decode_entities, TOKEN_PATTERN
from chatbot_filters import extract_filters


class IntegrationContractTest(unittest.TestCase):
    def test_checkpoint_intents_match_java_contract(self):
        checkpoint_path = DEFAULT_MODEL_DIR / "joint_model.pt"
        if not checkpoint_path.is_file():
            self.skipTest("Local checkpoint is not distributed in Git")
        checkpoint = torch.load(checkpoint_path, map_location="cpu", weights_only=True, mmap=True)
        expected = {"COMPLAINT", "FALLBACK", "GREETING", "ORDER_STATUS", "PAYMENT_INFO", "PRODUCT_COMPARISON",
                    "PRODUCT_INFO", "PRODUCT_RECOMMENDATION", "PROMOTION", "RETURN_REFUND", "SHIPPING_INFO"}
        self.assertEqual(set(checkpoint["intent2id"]), expected)
        self.assertEqual(checkpoint["epoch"], 8)
        self.assertEqual(set(checkpoint["ner2id"]), {"O", "B-PRODUCT", "I-PRODUCT", "B-COLOR", "I-COLOR"})

    def test_example_uses_canonical_version(self):
        example = json.loads((Path(__file__).parent / "analyze_example.json").read_text(encoding="utf-8"))
        self.assertEqual(example["response"]["modelVersion"], MODEL_VERSION)

    def test_missing_faq_seed_reuses_existing_demo_policy(self):
        import sys
        seed_dir = Path(__file__).resolve().parents[1] / "backend/scripts/seed"
        sys.path.insert(0, str(seed_dir))
        from fashion.fashion_demo import generated_faqs
        row = next(f for f in generated_faqs() if f["subtopic"] == "SHIPPING_TIME")
        sql = (seed_dir / "seed-phobert-faq.sql").read_text(encoding="utf-8")
        self.assertIn(row["answer_template"], sql)
        self.assertIn("WHERE NOT EXISTS", sql)
        self.assertNotIn("UPDATE public.faqs", sql)

    def test_strict_budget_and_measurements(self):
        filters = extract_filters("Tìm áo thun đen size L dưới 300k")
        self.assertEqual(filters["size"], "L")
        self.assertEqual(filters["price_max"], 299999)
        self.assertEqual(extract_filters("cao 170cm nặng 65kg")["height_cm"], 170)
        self.assertIsNone(extract_filters("size L hoặc XL")["size"])

    def test_entities_keep_source_substrings(self):
        text = "áo thun đen"
        entities = _decode_entities(text, list(TOKEN_PATTERN.finditer(text)), ["B-PRODUCT", "I-PRODUCT", "I-PRODUCT"])
        self.assertEqual(entities, [{"type": "PRODUCT", "text": text}])

    def test_api_rejects_oversized_text(self):
        with self.assertRaises(ValueError):
            AnalyzeRequest(text="a" * 4001)


if __name__ == "__main__":
    unittest.main()
