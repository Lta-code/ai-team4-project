-- BE-10 seed core. The entrypoint owns the transaction and decides when to commit.
-- Shared verbatim by psql and JDBC tests. No startup/Flyway hook, DDL or grants.
-- Local settings be10.dataset / expected_database / expected_role are required.
DO $be10$
DECLARE
    dataset jsonb;
    development_import boolean := coalesce(current_setting('be10.execution_mode', true), '') = 'DEVELOPMENT_IMPORT';
    allowed_database text := CASE WHEN development_import THEN 'ai_chatbot_dev' ELSE 'ai_chatbot_test' END;
    allowed_role text := CASE WHEN development_import THEN 'ai_chatbot_app' ELSE 'ai_chatbot_test_app' END;
    item jsonb;
    existing_product public.products%ROWTYPE;
    existing_faq public.faqs%ROWTYPE;
    supplied_id uuid;
    pair_count integer;
    changed_field text;
    product_inserted integer := 0;
    product_skipped integer := 0;
    faq_inserted integer := 0;
    faq_skipped integer := 0;
    verified_products integer;
    verified_faqs integer;
BEGIN
    IF current_database() <> allowed_database
       OR current_setting('be10.expected_database', true) IS DISTINCT FROM current_database()
       OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
       OR inet_server_port() IS DISTINCT FROM 5432
       OR current_schema() IS DISTINCT FROM 'public' THEN
        RAISE EXCEPTION 'BE10_TARGET_MISMATCH' USING ERRCODE = 'P0001';
    END IF;
    IF current_user <> allowed_role
       OR session_user <> current_user
       OR current_setting('be10.expected_role', true) IS DISTINCT FROM current_user::text THEN
        RAISE EXCEPTION 'BE10_IDENTITY_MISMATCH' USING ERRCODE = 'P0001';
    END IF;
    IF NOT has_table_privilege(current_user, 'public.products', 'SELECT')
       OR NOT has_table_privilege(current_user, 'public.products', 'INSERT')
       OR NOT has_table_privilege(current_user, 'public.faqs', 'SELECT')
       OR NOT has_table_privilege(current_user, 'public.faqs', 'INSERT') THEN
        RAISE EXCEPTION 'BE10_PERMISSION_DENIED' USING ERRCODE = '42501';
    END IF;

    BEGIN
        dataset := current_setting('be10.dataset', true)::jsonb;
    EXCEPTION WHEN invalid_text_representation THEN
        RAISE EXCEPTION 'BE10_INVALID_JSON' USING ERRCODE = '22023';
    END;
    IF jsonb_typeof(dataset) IS DISTINCT FROM 'object' THEN
        RAISE EXCEPTION 'BE10_VALIDATION field=dataset' USING ERRCODE = '22023';
    END IF;
    IF NOT dataset ?& ARRAY['classification','source_version','products','faqs']
       OR dataset - ARRAY['classification','source_version','products','faqs'] <> '{}'::jsonb
       OR coalesce(dataset->>'classification', '') NOT IN ('TEST_FIXTURE','DEMO_DATASET')
       OR (development_import AND dataset->>'classification' <> 'DEMO_DATASET')
       OR jsonb_typeof(dataset->'source_version') IS DISTINCT FROM 'string'
       OR btrim(dataset->>'source_version') = ''
       OR char_length(dataset->>'source_version') > 120
       OR jsonb_typeof(dataset->'products') IS DISTINCT FROM 'array'
       OR jsonb_typeof(dataset->'faqs') IS DISTINCT FROM 'array' THEN
        RAISE EXCEPTION 'BE10_VALIDATION field=manifest' USING ERRCODE = '22023';
    END IF;
    IF dataset->>'classification' = 'DEMO_DATASET'
       AND dataset->>'source_version' IS DISTINCT FROM 'electronics-retail-v2.1.0' THEN
        RAISE EXCEPTION 'BE10_VALIDATION field=source_version' USING ERRCODE = '22023';
    END IF;
    IF jsonb_array_length(dataset->'products') = 0 OR jsonb_array_length(dataset->'faqs') = 0 THEN
        RAISE EXCEPTION 'BE10_VALIDATION field=empty_dataset' USING ERRCODE = '22023';
    END IF;

    -- Validate every source row before any DML. Preserve values; never coerce/round.
    FOR item IN SELECT value FROM jsonb_array_elements(dataset->'products') LOOP
        IF jsonb_typeof(item) IS DISTINCT FROM 'object' THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=product' USING ERRCODE = '22023';
        END IF;
        IF NOT item ?& ARRAY['sku','name','category','price','stock_qty','attributes_json','is_active']
           OR item - ARRAY['id','sku','name','category','price','stock_qty','attributes_json','is_active'] <> '{}'::jsonb THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=product_fields' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'sku') IS DISTINCT FROM 'string'
           OR btrim(item->>'sku') = '' OR char_length(item->>'sku') > 80 THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=sku' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'name') IS DISTINCT FROM 'string'
           OR btrim(item->>'name') = '' OR char_length(item->>'name') > 255 THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=name' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'category') NOT IN ('string','null')
           OR char_length(item->>'category') > 120 THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=category' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'price') NOT IN ('number','null') THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=price' USING ERRCODE = '22023';
        END IF;
        IF item->>'price' IS NOT NULL AND
           ((item->>'price')::numeric < 0 OR (item->>'price')::numeric > 9999999999.99
            OR (item->>'price')::numeric <> trunc((item->>'price')::numeric, 2)) THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=price' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'stock_qty') NOT IN ('number','null') THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=stock_qty' USING ERRCODE = '22023';
        END IF;
        IF item->>'stock_qty' IS NOT NULL AND
           ((item->>'stock_qty')::numeric < 0 OR (item->>'stock_qty')::numeric > 2147483647
            OR (item->>'stock_qty')::numeric <> trunc((item->>'stock_qty')::numeric)) THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=stock_qty' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'attributes_json') IS DISTINCT FROM 'object' THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=attributes_json' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'is_active') IS DISTINCT FROM 'boolean' THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=is_active' USING ERRCODE = '22023';
        END IF;
        IF item ? 'id' AND (jsonb_typeof(item->'id') IS DISTINCT FROM 'string'
           OR item->>'id' !~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$') THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=product_id' USING ERRCODE = '22023';
        END IF;
    END LOOP;

    FOR item IN SELECT value FROM jsonb_array_elements(dataset->'faqs') LOOP
        IF jsonb_typeof(item) IS DISTINCT FROM 'object' THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=faq' USING ERRCODE = '22023';
        END IF;
        IF NOT item ?& ARRAY['id','intent_code','subtopic','question','answer_template','is_active']
           OR item - ARRAY['id','intent_code','subtopic','question','answer_template','is_active'] <> '{}'::jsonb THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=faq_fields' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'id') IS DISTINCT FROM 'string'
           OR item->>'id' !~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$' THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=faq_id' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'intent_code') IS DISTINCT FROM 'string'
           OR item->>'intent_code' NOT IN ('PRODUCT_SEARCH','PRODUCT_INFO','SHIPPING_POLICY','RETURN_POLICY','HUMAN_SUPPORT','OTHER') THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=intent_code' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'subtopic') IS DISTINCT FROM 'string'
           OR btrim(item->>'subtopic') = '' OR char_length(item->>'subtopic') > 80 THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=subtopic' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'question') IS DISTINCT FROM 'string' OR btrim(item->>'question') = ''
           OR jsonb_typeof(item->'answer_template') IS DISTINCT FROM 'string' OR btrim(item->>'answer_template') = '' THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=faq_content' USING ERRCODE = '22023';
        END IF;
        IF jsonb_typeof(item->'is_active') IS DISTINCT FROM 'boolean' THEN
            RAISE EXCEPTION 'BE10_VALIDATION field=faq_is_active' USING ERRCODE = '22023';
        END IF;
    END LOOP;

    IF EXISTS (SELECT 1 FROM jsonb_array_elements(dataset->'products') GROUP BY value->>'sku' HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'BE10_DUPLICATE_SKU' USING ERRCODE = '22023';
    END IF;
    IF EXISTS (SELECT 1 FROM jsonb_array_elements(dataset->'products') WHERE value ? 'id' GROUP BY (value->>'id')::uuid HAVING count(*) > 1)
       OR EXISTS (SELECT 1 FROM jsonb_array_elements(dataset->'faqs') GROUP BY (value->>'id')::uuid HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'BE10_DUPLICATE_ID' USING ERRCODE = '22023';
    END IF;
    -- One row per source pair. Existing inactive history is preserved.
    IF EXISTS (SELECT 1 FROM jsonb_array_elements(dataset->'faqs')
               GROUP BY value->>'intent_code', value->>'subtopic' HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'BE10_DUPLICATE_FAQ_PAIR' USING ERRCODE = '22023';
    END IF;

    FOR item IN SELECT value FROM jsonb_array_elements(dataset->'products') LOOP
        supplied_id := (item->>'id')::uuid;
        SELECT * INTO existing_product FROM public.products WHERE sku = item->>'sku';
        IF FOUND THEN
            changed_field := CASE
                WHEN supplied_id IS NOT NULL AND existing_product.id <> supplied_id THEN 'id'
                WHEN existing_product.name IS DISTINCT FROM item->>'name' THEN 'name'
                WHEN existing_product.category IS DISTINCT FROM item->>'category' THEN 'category'
                WHEN existing_product.price IS DISTINCT FROM (item->>'price')::numeric THEN 'price'
                WHEN existing_product.stock_qty IS DISTINCT FROM (item->>'stock_qty')::integer THEN 'stock_qty'
                WHEN existing_product.attributes_json IS DISTINCT FROM item->'attributes_json' THEN 'attributes_json'
                WHEN existing_product.is_active IS DISTINCT FROM (item->>'is_active')::boolean THEN 'is_active'
                ELSE NULL END;
            IF changed_field IS NOT NULL THEN
                RAISE EXCEPTION 'BE10_PRODUCT_CONFLICT sku=% field=% products_inserted_before_failure=%',
                    item->>'sku', changed_field, product_inserted USING ERRCODE = 'P0001';
            END IF;
            product_skipped := product_skipped + 1;
        ELSE
            IF supplied_id IS NOT NULL AND EXISTS (SELECT 1 FROM public.products WHERE id = supplied_id) THEN
                RAISE EXCEPTION 'BE10_PRODUCT_CONFLICT sku=% field=id', item->>'sku' USING ERRCODE = 'P0001';
            END IF;
            INSERT INTO public.products (id,sku,name,category,price,stock_qty,attributes_json,is_active)
            VALUES (coalesce(supplied_id,gen_random_uuid()),item->>'sku',item->>'name',item->>'category',
                    (item->>'price')::numeric,(item->>'stock_qty')::integer,item->'attributes_json',(item->>'is_active')::boolean);
            product_inserted := product_inserted + 1;
        END IF;
    END LOOP;

    FOR item IN SELECT value FROM jsonb_array_elements(dataset->'faqs') LOOP
        supplied_id := (item->>'id')::uuid;
        SELECT * INTO existing_faq FROM public.faqs WHERE id = supplied_id;
        IF FOUND THEN
            changed_field := CASE
                WHEN existing_faq.intent_code IS DISTINCT FROM item->>'intent_code' THEN 'intent_code'
                WHEN existing_faq.subtopic IS DISTINCT FROM item->>'subtopic' THEN 'subtopic'
                WHEN existing_faq.question IS DISTINCT FROM item->>'question' THEN 'question'
                WHEN existing_faq.answer_template IS DISTINCT FROM item->>'answer_template' THEN 'answer_template'
                WHEN existing_faq.is_active IS DISTINCT FROM (item->>'is_active')::boolean THEN 'is_active'
                ELSE NULL END;
            IF changed_field IS NOT NULL THEN
                RAISE EXCEPTION 'BE10_FAQ_CONFLICT id=% field=% products_inserted_before_failure=%',
                    supplied_id,changed_field,product_inserted USING ERRCODE = 'P0001';
            END IF;
            faq_skipped := faq_skipped + 1;
        ELSE
            SELECT count(*) INTO pair_count FROM public.faqs
                WHERE intent_code = item->>'intent_code' AND subtopic = item->>'subtopic';
            IF pair_count > 1 THEN
                RAISE EXCEPTION 'BE10_FAQ_AMBIGUOUS intent=% subtopic=% products_inserted_before_failure=%',
                    item->>'intent_code',item->>'subtopic',product_inserted USING ERRCODE = 'P0001';
            ELSIF pair_count = 1 THEN
                RAISE EXCEPTION 'BE10_FAQ_CONFLICT id=% field=pair_identity products_inserted_before_failure=%',
                    supplied_id,product_inserted USING ERRCODE = 'P0001';
            END IF;
            INSERT INTO public.faqs (id,intent_code,subtopic,question,answer_template,is_active)
            VALUES (supplied_id,item->>'intent_code',item->>'subtopic',item->>'question',
                    item->>'answer_template',(item->>'is_active')::boolean);
            faq_inserted := faq_inserted + 1;
        END IF;
    END LOOP;

    -- Read back every source-controlled field before reporting transaction-scoped success.
    SELECT count(*) INTO verified_products FROM jsonb_array_elements(dataset->'products') s
      JOIN public.products p ON p.sku = s.value->>'sku'
      WHERE (NOT s.value ? 'id' OR p.id = (s.value->>'id')::uuid)
        AND p.name IS NOT DISTINCT FROM s.value->>'name'
        AND p.category IS NOT DISTINCT FROM s.value->>'category'
        AND p.price IS NOT DISTINCT FROM (s.value->>'price')::numeric
        AND p.stock_qty IS NOT DISTINCT FROM (s.value->>'stock_qty')::integer
        AND p.attributes_json IS NOT DISTINCT FROM s.value->'attributes_json'
        AND p.is_active IS NOT DISTINCT FROM (s.value->>'is_active')::boolean;
    SELECT count(*) INTO verified_faqs FROM jsonb_array_elements(dataset->'faqs') s
      JOIN public.faqs f ON f.id = (s.value->>'id')::uuid
      WHERE f.intent_code IS NOT DISTINCT FROM s.value->>'intent_code'
        AND f.subtopic IS NOT DISTINCT FROM s.value->>'subtopic'
        AND f.question IS NOT DISTINCT FROM s.value->>'question'
        AND f.answer_template IS NOT DISTINCT FROM s.value->>'answer_template'
        AND f.is_active IS NOT DISTINCT FROM (s.value->>'is_active')::boolean;
    IF verified_products <> jsonb_array_length(dataset->'products')
       OR verified_faqs <> jsonb_array_length(dataset->'faqs') THEN
        RAISE EXCEPTION 'BE10_POSTCONDITION_FAILED' USING ERRCODE = 'P0001';
    END IF;
    PERFORM set_config('be10.result', jsonb_build_object(
        'database',current_database(),'role',current_user,'source_version',dataset->>'source_version',
        'classification',dataset->>'classification','scope','TRANSACTION_ONLY_NOT_COMMITTED',
        'expected_products',jsonb_array_length(dataset->'products'),'expected_faqs',jsonb_array_length(dataset->'faqs'),
        'products_inserted',product_inserted,'products_skipped',product_skipped,
        'faqs_inserted',faq_inserted,'faqs_skipped',faq_skipped,
        'verified_products',verified_products,'verified_faqs',verified_faqs)::text,true);
END
$be10$;
