from copy import deepcopy
import json
from pathlib import Path
import unittest

import fashion_demo as demo


class FashionDemoTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        path = Path(__file__).with_name("fashion-demo-v1.0.0.json")
        cls.dataset = demo.decode(path.read_bytes())
        cls.rows = demo.to_rows(cls.dataset)

    def test_exact_source_field_preservation(self):
        source = self.dataset["source"]
        self.assertEqual((30, 180, 60), tuple(len(source[key]) for key in ("products", "variants", "aliases")))
        mapped = {row["attributes_json"]["source"]["product"]["product_id"]: row for row in self.rows["products"]}
        self.assertEqual(30, len({row["id"] for row in mapped.values()}))
        self.assertEqual(30, len({row["sku"] for row in mapped.values()}))
        for original in source["products"]:
            key = original["product_id"]
            row = mapped[key]
            attrs = row["attributes_json"]
            self.assertEqual(original, attrs["source"]["product"])
            self.assertEqual(original["product_name"], row["name"])
            self.assertEqual("FP-" + key[1:], row["sku"])
            self.assertEqual(demo.CATEGORIES[original["category"]], row["category"])
            self.assertIsNone(row["stock_qty"])
            self.assertEqual([v for v in source["variants"] if v["product_id"] == key], attrs["source"]["variants"])
            self.assertEqual([a for a in source["aliases"] if a["product_id"] == key], attrs["source"]["aliases"])
            self.assertEqual({row["price"]}, {v["price"] for v in attrs["source"]["variants"]})

    def test_all_sizes_and_pairs_mapped_without_guesses(self):
        size_count = zero_count = null_count = 0
        for row in self.rows["products"]:
            attrs = row["attributes_json"]
            fashion = attrs["fashion"]
            source = attrs["source"]["variants"]
            self.assertEqual({demo.norm(v["color"]) for v in source}, set(fashion["colors"]))
            self.assertEqual({v["size"].upper() for v in source}, {s["code"] for s in fashion["sizes"]})
            for size in fashion["sizes"]:
                for unit in ("height_cm", "weight_kg"):
                    self.assertGreater(size[unit]["min"], 0)
                    self.assertLess(size[unit]["min"], size[unit]["max"])
            size_count += len(fashion["sizes"])
            self.assertEqual(
                {(demo.norm(v["color"]), v["size"].upper()): v["stock_quantity"] for v in source},
                {(v["color"], v["size"]): v["stock_qty"] for v in fashion["variants"]},
            )
            zero_count += sum(v["stock_qty"] == 0 for v in fashion["variants"])
            null_count += sum(v["stock_qty"] is None for v in fashion["variants"])
        self.assertEqual((90, 18, 0), (size_count, zero_count, null_count))
        self.assertTrue(demo.valid_stock(None))
        self.assertTrue(demo.valid_stock(0))
        self.assertFalse(demo.valid_stock(False))

    def test_known_missing_variant_images_remain_null(self):
        variants = self.dataset["source"]["variants"]
        self.assertEqual(129, sum(v["variant_image_url"] is None for v in variants))
        self.assertTrue(all(demo.https_url(v["variant_image_url"]) for v in variants if v["variant_image_url"] is not None))

    def test_rejects_duplicate_json_keys_and_nonfinite_numbers(self):
        for raw in (b'{"products": [], "products": []}', b'{"stock":NaN}'):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                demo.decode(raw)

    def test_rejects_duplicate_ids_skus_orphaned_rows_and_pairs(self):
        for key, fields, expected in (
            ("products", {"product_id": "P002"}, "duplicate product ID"),
            ("variants", {"product_id": "P999"}, "orphan"),
            ("variants", {"sku": self.dataset["source"]["variants"][1]["sku"]}, "duplicate variant SKU"),
            ("variants", {"color": self.dataset["source"]["variants"][1]["color"],
                          "size": self.dataset["source"]["variants"][1]["size"]}, "duplicate normalized color-size"),
        ):
            with self.subTest(key=key, fields=fields):
                data = deepcopy(self.dataset)
                data["source"][key][0].update(fields)
                with self.assertRaisesRegex(ValueError, expected):
                    demo.to_rows(data)

    def test_rejects_unsupported_size_invalid_money_and_stock(self):
        for fields, expected in (
            ({"size": "DUAL"}, "unsupported color or size"),
            ({"price": -1}, "invalid price or stock"),
            ({"price": 1000.125}, "invalid price or stock"),
            ({"price": True}, "invalid price or stock"),
            ({"stock_quantity": -1}, "invalid price or stock"),
            ({"stock_quantity": 0.5}, "invalid price or stock"),
            ({"price": 119000}, "variant prices cannot be represented"),
        ):
            with self.subTest(fields=fields):
                data = deepcopy(self.dataset)
                data["source"]["variants"][0].update(fields)
                with self.assertRaisesRegex(ValueError, expected):
                    demo.to_rows(data)

    def test_rejects_alias_collisions_against_product_names_or_aliases(self):
        data = deepcopy(self.dataset)
        data["source"]["aliases"][0]["alias"] = data["source"]["products"][1]["product_name"].upper()
        with self.assertRaisesRegex(ValueError, "ambiguous alias"):
            demo.to_rows(data)
        data = deepcopy(self.dataset)
        data["source"]["aliases"][1]["alias"] = "  " + data["source"]["aliases"][0]["alias"].upper() + "  "
        with self.assertRaisesRegex(ValueError, "ambiguous alias"):
            demo.to_rows(data)

    def test_rejects_changed_sizing_ranges_and_activating_unhandled_faq(self):
        data = deepcopy(self.dataset)
        height = data["size_charts"]["P001"]["sizes"][0]["height_cm"]
        height["max"] = height["min"] - 1
        with self.assertRaisesRegex(ValueError, "Size charts differ"):
            demo.to_rows(data)
        data = deepcopy(self.dataset)
        data["faqs"][0]["is_active"] = True
        with self.assertRaisesRegex(ValueError, "FAQ content or activation"):
            demo.to_rows(data)

    def test_approved_intents_and_clear_policy_labels(self):
        faqs = self.rows["faqs"]
        self.assertEqual(24, len(faqs))
        self.assertEqual(24, len({f["subtopic"] for f in faqs}))
        self.assertEqual(24, len({f["id"] for f in faqs}))
        self.assertEqual(demo.ACTIVE_FAQ_KEYS, {(f["intent_code"], f["subtopic"]) for f in faqs if f["is_active"]})
        self.assertTrue(all(f["answer_template"].startswith(demo.FICTIONAL) for f in faqs
                            if f["intent_code"] in {"SHIPPING_POLICY", "RETURN_POLICY", "OTHER"}))

    def test_seed_payload_is_lossless_and_guard_precedes_dml(self):
        sql = demo.render_sql(self.dataset)
        self.assertEqual(self.rows, json.loads(sql.split("$fashion_data$")[1]))
        self.assertLess(sql.index("FASHION_DEMO_TARGET_MISMATCH"), sql.index("INSERT INTO public.products"))
        self.assertIn(f"current_database() <> '{demo.DATABASE}'", sql)
        self.assertIn(f"current_user::text <> '{demo.SEED_ROLE}'", sql)
        self.assertIn("BEGIN ISOLATION LEVEL SERIALIZABLE;", sql)
        self.assertEqual(2, sql.count("ON CONFLICT DO NOTHING"))
        self.assertIn("FASHION_DEMO_CONFLICT", sql)
        self.assertTrue(sql.endswith("COMMIT;\n"))
        self.assertNotRegex(sql, r"(?mi)^\s*(?:UPDATE|DELETE|TRUNCATE|GRANT|DROP)\b")

    def test_local_seed_preserves_existing_faqs_and_has_stable_product_ids(self):
        sql = demo.render_sql(self.dataset, local_demo=True, role="postgres")
        payload = json.loads(sql.split("$fashion_data$")[1])
        self.assertEqual(self.rows["products"], payload["products"])
        self.assertEqual([], payload["faqs"])
        self.assertIn("current_database() <> 'ai_chatbot_dev'", sql)
        self.assertIn("current_user::text <> 'postgres'", sql)
        self.assertIn("ON CONFLICT DO NOTHING", sql)
        self.assertNotIn("INSERT INTO public.faqs", sql)
        self.assertNotIn("NULL::public.faqs", sql)
        self.assertNotRegex(sql, r"(?mi)^\s*(?:UPDATE|DELETE|TRUNCATE|GRANT|DROP)\b")
        self.assertEqual(sql, demo.render_sql(self.dataset, local_demo=True, role="postgres"))
        with self.assertRaises(ValueError):
            demo.render_sql(self.dataset, local_demo=True, role="postgres'; DROP DATABASE x;")

    def test_verify_source_compares_json_not_whitespace_hash(self):
        differently_formatted = json.dumps(self.dataset["source"], ensure_ascii=False).encode("utf-8")
        self.assertEqual(self.rows, demo.to_rows(self.dataset, differently_formatted))


if __name__ == "__main__":
    unittest.main()
