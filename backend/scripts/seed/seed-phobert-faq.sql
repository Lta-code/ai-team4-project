\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN
    IF current_database() <> 'ai_chatbot_dev' THEN
        RAISE EXCEPTION 'PhoBERT demo FAQ requires ai_chatbot_dev';
    END IF;
END $$;
-- Only the missing demo SHIPPING_TIME from fashion_demo.py; never overwrite/re-enable existing policy.
INSERT INTO public.faqs(intent_code, subtopic, question, answer_template, is_active)
SELECT 'SHIPPING_POLICY', 'SHIPPING_TIME', 'Giao hàng trong bao lâu?',
       'Chính sách hư cấu của cửa hàng demo. Thời gian minh họa là 2–4 ngày làm việc. Đây là thông tin mô phỏng, không phải cam kết giao hàng.', TRUE
WHERE NOT EXISTS (SELECT 1 FROM public.faqs WHERE intent_code = 'SHIPPING_POLICY' AND subtopic = 'SHIPPING_TIME')
ON CONFLICT DO NOTHING;
COMMIT;
