\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN
  IF current_database() <> 'ai_chatbot_dev' THEN RAISE EXCEPTION 'Requires ai_chatbot_dev'; END IF;
  IF EXISTS (SELECT 1 FROM public.faqs WHERE intent_code='RETURN_POLICY' AND subtopic='RETURN_CONDITIONS' AND is_active
    AND answer_template NOT IN (
      'Bạn gửi mã đơn, ngày nhận và tình trạng sản phẩm để đối chiếu điều kiện đổi trả áp dụng cho đơn hàng.',
      'Dạ, ATELIER 4 hỗ trợ đổi sản phẩm trong vòng 7 ngày với điều kiện sản phẩm còn nguyên nhãn và chưa qua sử dụng. Nếu bạn cần hỗ trợ đổi sản phẩm, shop rất sẵn lòng hướng dẫn thêm ạ.'))
  THEN RAISE EXCEPTION 'Policy changed; review instead of overwriting'; END IF;
END $$;
-- Retain the previous answer as inactive history, replace only the known baseline demo key.
UPDATE public.faqs SET is_active=FALSE, updated_at=CURRENT_TIMESTAMP
WHERE intent_code='RETURN_POLICY' AND subtopic='RETURN_CONDITIONS' AND is_active
  AND answer_template='Bạn gửi mã đơn, ngày nhận và tình trạng sản phẩm để đối chiếu điều kiện đổi trả áp dụng cho đơn hàng.';
INSERT INTO public.faqs(intent_code,subtopic,question,answer_template,is_active)
SELECT 'RETURN_POLICY','RETURN_CONDITIONS','Điều kiện đổi trả là gì?',
  'Dạ, ATELIER 4 hỗ trợ đổi sản phẩm trong vòng 7 ngày với điều kiện sản phẩm còn nguyên nhãn và chưa qua sử dụng. Nếu bạn cần hỗ trợ đổi sản phẩm, shop rất sẵn lòng hướng dẫn thêm ạ.',TRUE
WHERE NOT EXISTS (SELECT 1 FROM public.faqs WHERE intent_code='RETURN_POLICY' AND subtopic='RETURN_CONDITIONS' AND is_active);
COMMIT;
