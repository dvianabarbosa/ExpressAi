-- Baseline schema.
--
-- Squashed from the first release's migration history. Generated with
-- pg_dump --schema-only --no-owner --no-privileges --no-comments on PostgreSQL 16, then stripped
-- of SET lines, psql meta-commands and flyway_schema_history. No reference rows are needed:
-- a fresh install starts empty. docs/self-hosting/operating.md explains how to verify a squash.

--
-- Name: account_ai_keys; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.account_ai_keys (
    user_id text NOT NULL,
    provider character varying(16) NOT NULL,
    key_cipher text NOT NULL,
    key_last4 character varying(4) NOT NULL,
    status character varying(16) DEFAULT 'ACTIVE'::character varying NOT NULL,
    verified_at timestamp with time zone NOT NULL,
    failing_since timestamp with time zone,
    failing_reason character varying(16),
    failing_notified_at timestamp with time zone,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: account_subscriptions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.account_subscriptions (
    user_id text NOT NULL,
    plan text DEFAULT 'FREE'::text NOT NULL,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    stripe_customer_id text,
    stripe_subscription_id text,
    current_period_end timestamp with time zone,
    cancel_at_period_end boolean DEFAULT false NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: account_usage_counters; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.account_usage_counters (
    user_id text NOT NULL,
    period character varying(7) NOT NULL,
    messages_used integer DEFAULT 0 NOT NULL
);

--
-- Name: accounts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.accounts (
    id text NOT NULL,
    user_id text NOT NULL,
    type text NOT NULL,
    provider character varying(191) NOT NULL,
    provider_account_id character varying(191) NOT NULL,
    refresh_token text,
    access_token text,
    expires_at integer,
    token_type text,
    scope text,
    id_token text,
    session_state text
);

--
-- Name: announcement_schedules; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.announcement_schedules (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    name character varying(255) NOT NULL,
    template_name character varying(255) NOT NULL,
    language character varying(32) NOT NULL,
    header_params text,
    body_params text,
    quick_reply_payloads text,
    recipient_conversation_ids text,
    send_days text NOT NULL,
    send_hour integer NOT NULL,
    send_minute integer NOT NULL,
    timezone character varying(64) NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    last_sent_date date,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: api_idempotency_keys; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.api_idempotency_keys (
    bot_id character varying(64) NOT NULL,
    idem_key character varying(128) NOT NULL,
    fingerprint character varying(64) NOT NULL,
    response_id character varying(255),
    created_at timestamp with time zone NOT NULL
);

--
-- Name: api_keys; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.api_keys (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    name character varying(128) NOT NULL,
    key_prefix character varying(16) NOT NULL,
    last4 character varying(4) NOT NULL,
    key_hash character varying(64) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    last_used_at timestamp with time zone,
    revoked_at timestamp with time zone
);

--
-- Name: appointments; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.appointments (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    conversation_id character varying(64) NOT NULL,
    appointment_at timestamp with time zone NOT NULL,
    summary text NOT NULL,
    status character varying(16) NOT NULL,
    calendar_event_id character varying(256),
    created_at timestamp with time zone NOT NULL,
    reminded_at timestamp with time zone
);

--
-- Name: conversations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.conversations (
    id text NOT NULL,
    bot_id text NOT NULL,
    whatsapp_jid character varying(191) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    bot_paused_at timestamp with time zone,
    display_phone character varying(10),
    daily_reminder_opt_in boolean DEFAULT false NOT NULL,
    daily_reminder_opt_in_at timestamp with time zone,
    last_daily_reminder_at timestamp with time zone,
    daily_reminder_hour_local integer,
    daily_reminder_minute_local integer,
    marketing_opt_out boolean DEFAULT false NOT NULL,
    marketing_opt_out_at timestamp with time zone,
    hidden_at timestamp with time zone,
    referral_code character varying(32),
    completed_order_count integer DEFAULT 0 NOT NULL,
    first_order_at timestamp with time zone,
    context_checkpoint_at timestamp with time zone,
    owner_last_read_at timestamp with time zone,
    channel character varying(16) DEFAULT 'WHATSAPP'::character varying NOT NULL,
    external_username character varying(64),
    meal_planner jsonb,
    last_inbound_call_at timestamp with time zone,
    last_media_reply_at timestamp with time zone,
    kind character varying(16) DEFAULT 'CUSTOMER'::character varying NOT NULL,
    contact_name character varying(191),
    customer_memory jsonb,
    paused_by_contact boolean DEFAULT false NOT NULL,
    supervisor_note character varying(500),
    supervisor_note_at timestamp with time zone,
    flag_reason character varying(200),
    flagged_at timestamp with time zone,
    owner_read_at timestamp with time zone,
    owner_greeted_at timestamp with time zone
);

--
-- Name: messages; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.messages (
    id text NOT NULL,
    conversation_id text NOT NULL,
    role text NOT NULL,
    content text NOT NULL,
    created_at timestamp with time zone NOT NULL,
    manual_reply boolean DEFAULT false NOT NULL,
    delivery_status character varying(20) DEFAULT 'SENT'::character varying NOT NULL,
    waba_message_id character varying(255),
    failure_reason text,
    media_type text,
    media_mime_type text,
    media_filename text,
    media_storage_key text,
    origin character varying(16),
    action_card character varying(32)
);

--
-- Name: owner_action_log; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.owner_action_log (
    id text NOT NULL,
    conversation_id text NOT NULL,
    tool character varying(64) NOT NULL,
    summary text NOT NULL,
    status character varying(16) NOT NULL,
    detail text,
    settled_at timestamp with time zone NOT NULL,
    actor character varying(16) DEFAULT 'OWNER'::character varying NOT NULL,
    target_conversation_id text
);

--
-- Name: payments; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.payments (
    id text NOT NULL,
    bot_id text NOT NULL,
    bot_asset_id text,
    conversation_id text NOT NULL,
    owner_user_id text NOT NULL,
    stripe_account_id character varying(191) NOT NULL,
    stripe_checkout_session_id character varying(191),
    stripe_payment_intent_id character varying(191),
    status character varying(32) NOT NULL,
    amount_minor bigint,
    currency character varying(3),
    created_at timestamp with time zone NOT NULL,
    completed_at timestamp with time zone,
    stripe_checkout_url text,
    daily_order_pledge_id text,
    CONSTRAINT payments_amount_minor_nonneg_chk CHECK (((amount_minor IS NULL) OR (amount_minor >= 0))),
    CONSTRAINT payments_status_chk CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'COMPLETED'::character varying, 'FAILED'::character varying, 'EXPIRED'::character varying, 'REFUNDED'::character varying])::text[])))
);

--
-- Name: voice_calls; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.voice_calls (
    id text NOT NULL,
    external_call_id text NOT NULL,
    bot_id text NOT NULL,
    conversation_id text NOT NULL,
    direction character varying(16) NOT NULL,
    outcome character varying(24) NOT NULL,
    started_at timestamp with time zone NOT NULL,
    ended_at timestamp with time zone,
    duration_seconds integer DEFAULT 0 NOT NULL,
    transcript text,
    summary text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    paid_by character varying(16) DEFAULT 'PLATFORM'::character varying NOT NULL
);

--
-- Name: assistant_activity; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.assistant_activity AS
 SELECT c.bot_id,
    c.id AS conversation_id,
    (c.channel)::text AS channel,
        CASE
            WHEN ((m.origin)::text = 'HANDOFF'::text) THEN 'HANDOFF'::text
            WHEN (m.role = 'USER'::text) THEN 'CUSTOMER_MESSAGE'::text
            WHEN ((m.role = 'OWNER'::text) OR m.manual_reply) THEN 'OWNER_REPLY'::text
            WHEN ((m.origin)::text = 'BULK'::text) THEN 'BULK_SEND'::text
            ELSE 'ASSISTANT_REPLY'::text
        END AS kind,
    m.created_at AS at
   FROM (public.messages m
     JOIN public.conversations c ON ((c.id = m.conversation_id)))
  WHERE (((c.kind)::text <> 'OWNER_ADMIN'::text) AND (c.hidden_at IS NULL) AND ((m.origin)::text IS DISTINCT FROM 'CALL_LOG'::text))
UNION ALL
 SELECT v.bot_id,
    v.conversation_id,
    v.channel,
        CASE
            WHEN (v.previous_at IS NULL) THEN 'NEW_CUSTOMER'::text
            ELSE 'RETURNING_CUSTOMER'::text
        END AS kind,
    v.at
   FROM ( SELECT c.bot_id,
            c.id AS conversation_id,
            (c.channel)::text AS channel,
            m.created_at AS at,
            lag(m.created_at) OVER (PARTITION BY c.bot_id, c.id ORDER BY m.created_at) AS previous_at
           FROM (public.messages m
             JOIN public.conversations c ON ((c.id = m.conversation_id)))
          WHERE (((c.kind)::text <> 'OWNER_ADMIN'::text) AND (c.hidden_at IS NULL) AND (m.role = 'USER'::text) AND (m.origin IS NULL))) v
  WHERE ((v.previous_at IS NULL) OR ((v.at - v.previous_at) >= '01:00:00'::interval))
UNION ALL
 SELECT c.bot_id,
    c.id AS conversation_id,
    'VOICE'::text AS channel,
    'VOICE_CALL'::text AS kind,
    vc.started_at AS at
   FROM (public.voice_calls vc
     JOIN public.conversations c ON ((c.id = vc.conversation_id)))
  WHERE (((c.kind)::text <> 'OWNER_ADMIN'::text) AND (c.hidden_at IS NULL))
UNION ALL
 SELECT c.bot_id,
    c.id AS conversation_id,
    (c.channel)::text AS channel,
    'PAID_ORDER'::text AS kind,
    COALESCE(p.completed_at, p.created_at) AS at
   FROM (public.payments p
     JOIN public.conversations c ON ((c.id = p.conversation_id)))
  WHERE (((p.status)::text = 'COMPLETED'::text) AND ((c.kind)::text <> 'OWNER_ADMIN'::text) AND (c.hidden_at IS NULL))
UNION ALL
 SELECT c.bot_id,
    c.id AS conversation_id,
    (c.channel)::text AS channel,
    'SUPERVISOR_ACTION'::text AS kind,
    l.settled_at AS at
   FROM (public.owner_action_log l
     JOIN public.conversations c ON ((c.id = l.target_conversation_id)))
  WHERE (((l.actor)::text = 'SUPERVISOR'::text) AND ((c.kind)::text <> 'OWNER_ADMIN'::text) AND (c.hidden_at IS NULL));

--
-- Name: assistant_proposals; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.assistant_proposals (
    id text NOT NULL,
    bot_id text NOT NULL,
    owner_conversation_id text NOT NULL,
    kind character varying(32) NOT NULL,
    payload jsonb NOT NULL,
    summary text NOT NULL,
    status character varying(16) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    decided_at timestamp with time zone
);

--
-- Name: automation_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.automation_requests (
    id text NOT NULL,
    bot_id character varying(64) NOT NULL,
    requester_id character varying(64) NOT NULL,
    bot_category character varying(32) NOT NULL,
    description text NOT NULL,
    status character varying(16) NOT NULL,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: bot_admin_link_codes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.bot_admin_link_codes (
    bot_id text NOT NULL,
    code character varying(6) NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    pending_phone character varying(20),
    confirm_token_hash character varying(64),
    confirm_expires_at timestamp with time zone
);

--
-- Name: bot_assets; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.bot_assets (
    id text NOT NULL,
    bot_id text NOT NULL,
    user_id text NOT NULL,
    asset_type character varying(32) NOT NULL,
    name text NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    CONSTRAINT bot_assets_asset_type_chk CHECK (((asset_type)::text = ANY ((ARRAY['CATALOG'::character varying, 'DOCUMENT'::character varying])::text[])))
);

--
-- Name: bot_contacts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.bot_contacts (
    bot_id text NOT NULL,
    phone character varying(16) NOT NULL,
    name character varying(191),
    source character varying(16) NOT NULL,
    muted boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: bot_knowledge_entries; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.bot_knowledge_entries (
    id text NOT NULL,
    bot_id text NOT NULL,
    title character varying(120) NOT NULL,
    body character varying(2000) NOT NULL,
    source character varying(16) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: bots; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.bots (
    id text NOT NULL,
    user_id text NOT NULL,
    name text NOT NULL,
    personality text NOT NULL,
    avatar_url text,
    whatsapp_phone_number_id character varying(191),
    whatsapp_number text,
    status text DEFAULT 'CREATED'::text NOT NULL,
    reply_mode text DEFAULT 'ALL'::text NOT NULL,
    whitelist_numbers jsonb DEFAULT '[]'::jsonb NOT NULL,
    daily_message_limit integer,
    language character varying(5) DEFAULT 'es'::character varying NOT NULL,
    notification_email character varying(191),
    email_allowlist jsonb DEFAULT '[]'::jsonb NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    whatsapp_register_pin character varying(6),
    daily_reminder_enabled boolean DEFAULT false NOT NULL,
    daily_reminder_timezone character varying(64),
    daily_reminder_instruction text,
    order_cutoff_enabled boolean DEFAULT false NOT NULL,
    order_cutoff_hour integer,
    order_cutoff_minute integer,
    order_cutoff_timezone character varying(64),
    whatsapp_business_account_id character varying(191),
    daily_reminder_template_name character varying(512),
    daily_reminder_template_language character varying(16),
    daily_reminder_template_params jsonb DEFAULT '[]'::jsonb NOT NULL,
    daily_reminder_feed_url character varying(2048),
    batch_preorder_enabled boolean DEFAULT false NOT NULL,
    batch_min_rations integer DEFAULT 10 NOT NULL,
    capabilities jsonb DEFAULT '[]'::jsonb NOT NULL,
    operating_hours_enabled boolean DEFAULT false NOT NULL,
    operating_hours_timezone character varying(64),
    operating_hours jsonb DEFAULT '[]'::jsonb NOT NULL,
    referral_campaign jsonb,
    daily_reminder_weekly_values jsonb DEFAULT '[]'::jsonb NOT NULL,
    daily_reminder_date_overrides jsonb DEFAULT '[]'::jsonb NOT NULL,
    batch_prepay_enabled boolean DEFAULT false NOT NULL,
    batch_prepay_price_minor bigint,
    batch_prepay_delivery_fee_minor bigint,
    checkout_payment_methods jsonb DEFAULT '[]'::jsonb NOT NULL,
    batch_pickup_address text,
    category character varying(32) DEFAULT 'GENERAL'::character varying NOT NULL,
    coexistence boolean DEFAULT false NOT NULL,
    surveys jsonb DEFAULT '[]'::jsonb NOT NULL,
    instagram_user_id character varying(64),
    instagram_username character varying(191),
    instagram_access_token text,
    instagram_token_expires_at timestamp with time zone,
    instagram_connected_at timestamp with time zone,
    appointment_reminders_enabled boolean DEFAULT false NOT NULL,
    appointment_reminder_lead_hours integer,
    appointment_template_name character varying(512),
    appointment_template_language character varying(16),
    appointment_template_params jsonb DEFAULT '[]'::jsonb NOT NULL,
    vacation_enabled boolean DEFAULT false NOT NULL,
    vacation_start date,
    vacation_end date,
    vacation_timezone character varying(64),
    vacation_note text,
    voice_calls jsonb,
    brand_background character varying(7),
    brand_text character varying(7),
    brand_accent character varying(7),
    admin_phone character varying(20),
    admin_phone_verified_at timestamp with time zone,
    owner_alerts_enabled boolean DEFAULT true NOT NULL,
    owner_alerts_scope character varying(16) DEFAULT 'ALL'::character varying NOT NULL,
    timezone character varying(64) DEFAULT 'Europe/Madrid'::character varying NOT NULL,
    business_website text,
    business_description character varying(500),
    business_street character varying(200),
    business_city character varying(120),
    business_postal_code character varying(20),
    business_phone character varying(20),
    business_instagram character varying(30),
    business_maps_url text,
    website_knowledge_status character varying(16),
    website_knowledge text,
    website_fetch_requested_at timestamp with time zone,
    website_fetched_at timestamp with time zone,
    website_fetch_error character varying(500),
    voicemail_status character varying(16),
    voicemail_phone_number_id character varying(64),
    voicemail_media_id character varying(64),
    voicemail_script character varying(600),
    voicemail_requested_at timestamp with time zone,
    voicemail_configured_at timestamp with time zone,
    voicemail_error character varying(500),
    phone_contacts_sync boolean DEFAULT false NOT NULL,
    phone_contacts_synced_at timestamp with time zone,
    inbound_relay_only boolean DEFAULT false NOT NULL,
    avatar_mascot character varying(16),
    supervisor_brief_email boolean DEFAULT true NOT NULL,
    supervisor_urgent_email boolean DEFAULT true NOT NULL,
    avatar_hair character varying(16),
    avatar_hair_color character varying(16),
    avatar_glasses character varying(16),
    CONSTRAINT bots_batch_prepay_price_chk CHECK (((batch_prepay_price_minor IS NULL) OR (batch_prepay_price_minor >= 50))),
    CONSTRAINT bots_voicemail_status_chk CHECK (((voicemail_status IS NULL) OR ((voicemail_status)::text = ANY ((ARRAY['PENDING'::character varying, 'READY'::character varying, 'FAILED'::character varying, 'DISABLING'::character varying])::text[])))),
    CONSTRAINT bots_website_knowledge_status_chk CHECK (((website_knowledge_status IS NULL) OR ((website_knowledge_status)::text = ANY ((ARRAY['PENDING'::character varying, 'READY'::character varying, 'FAILED'::character varying])::text[]))))
);

--
-- Name: broadcast_recipients; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.broadcast_recipients (
    id character varying(64) NOT NULL,
    broadcast_id character varying(64) NOT NULL,
    conversation_id character varying(64) NOT NULL,
    whatsapp_jid character varying(191) NOT NULL,
    message_id character varying(64),
    waba_message_id character varying(255),
    delivery_status character varying(16) NOT NULL,
    failure_reason text,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: broadcasts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.broadcasts (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    template_name character varying(255) NOT NULL,
    language character varying(32) NOT NULL,
    header_params text,
    body_params text,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: catalog_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.catalog_items (
    id text NOT NULL,
    bot_asset_id text NOT NULL,
    user_id text NOT NULL,
    type character varying(32) NOT NULL,
    storage_key text NOT NULL,
    public_url text NOT NULL,
    content_type character varying(127) NOT NULL,
    size_bytes bigint NOT NULL,
    original_filename text NOT NULL,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: catalog_metadata; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.catalog_metadata (
    bot_asset_id text NOT NULL,
    meta_catalog_id character varying(191) NOT NULL,
    business_id character varying(191) NOT NULL,
    origin character varying(16) DEFAULT 'CREATED'::character varying NOT NULL,
    waba_connected_at timestamp with time zone,
    CONSTRAINT catalog_metadata_origin_chk CHECK (((origin)::text = ANY ((ARRAY['CREATED'::character varying, 'ATTACHED'::character varying])::text[])))
);

--
-- Name: daily_manual_orders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.daily_manual_orders (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    service_date date NOT NULL,
    rations integer NOT NULL,
    note text,
    created_at timestamp with time zone NOT NULL,
    CONSTRAINT daily_manual_orders_rations_check CHECK ((rations >= 1))
);

--
-- Name: daily_order_batches; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.daily_order_batches (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    service_date date NOT NULL,
    total_rations integer NOT NULL,
    min_rations integer NOT NULL,
    opened boolean NOT NULL,
    settled_at timestamp with time zone NOT NULL,
    decision_pending boolean DEFAULT false NOT NULL,
    decided_at timestamp with time zone
);

--
-- Name: daily_order_pledges; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.daily_order_pledges (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    conversation_id character varying(64) NOT NULL,
    service_date date NOT NULL,
    quantity integer NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    paid_quantity integer DEFAULT 0 NOT NULL,
    paid_at timestamp with time zone,
    CONSTRAINT daily_order_pledges_paid_qty_chk CHECK ((paid_quantity >= 0)),
    CONSTRAINT daily_order_pledges_quantity_check CHECK ((quantity >= 1))
);

--
-- Name: demo_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.demo_requests (
    id text NOT NULL,
    name text NOT NULL,
    email character varying(191) NOT NULL,
    message text,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: document_metadata; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.document_metadata (
    bot_asset_id text NOT NULL,
    storage_key text NOT NULL,
    public_url text NOT NULL,
    content_type character varying(127) NOT NULL,
    size_bytes bigint NOT NULL,
    original_filename text NOT NULL,
    extracted_text text DEFAULT ''::text NOT NULL
);

--
-- Name: instagram_posts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.instagram_posts (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    status character varying(32) NOT NULL,
    palette character varying(64) NOT NULL,
    caption text DEFAULT ''::text NOT NULL,
    hashtags text,
    owner_note text,
    scheduled_at timestamp with time zone,
    scheduled_timezone character varying(64),
    ig_media_id character varying(128),
    published_at timestamp with time zone,
    failure_reason text,
    created_at timestamp with time zone NOT NULL,
    slides text NOT NULL,
    carousel_requested boolean DEFAULT false NOT NULL,
    generation_started_at timestamp with time zone,
    design_mode character varying(16) DEFAULT 'TEMPLATE'::character varying NOT NULL,
    design_note text
);

--
-- Name: integrations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.integrations (
    id text NOT NULL,
    bot_id text NOT NULL,
    type text NOT NULL,
    enabled boolean DEFAULT false NOT NULL,
    config jsonb,
    calendar_id text,
    calendar_name text
);

--
-- Name: monday_menu_vouchers; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.monday_menu_vouchers (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    referrer_conversation_id character varying(64) NOT NULL,
    code character varying(48) NOT NULL,
    milestone integer NOT NULL,
    created_at timestamp with time zone NOT NULL,
    redeemed_at timestamp with time zone
);

--
-- Name: one_shot_reminders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.one_shot_reminders (
    id character varying(64) NOT NULL,
    conversation_id character varying(64) NOT NULL,
    fire_at timestamp with time zone NOT NULL,
    instruction text NOT NULL,
    created_at timestamp with time zone NOT NULL,
    fired_at timestamp with time zone,
    menu_dish text
);

--
-- Name: owner_conversation_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.owner_conversation_events (
    id text NOT NULL,
    bot_id text NOT NULL,
    conversation_id text NOT NULL,
    kind character varying(16) NOT NULL,
    contact_label character varying(191) NOT NULL,
    snippet character varying(160) NOT NULL,
    order_count integer DEFAULT 0 NOT NULL,
    previous_visit_at timestamp with time zone,
    occurred_at timestamp with time zone NOT NULL,
    notified_at timestamp with time zone,
    outcome character varying(16)
);

--
-- Name: owner_sent_emails; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.owner_sent_emails (
    message_id text NOT NULL,
    bot_id text NOT NULL,
    conversation_id text NOT NULL,
    to_address text NOT NULL,
    subject text NOT NULL,
    sent_at timestamp with time zone NOT NULL,
    replied_at timestamp with time zone,
    reply_from text,
    reply_subject text,
    notified_at timestamp with time zone
);

--
-- Name: owner_tasks; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.owner_tasks (
    id text NOT NULL,
    bot_id text NOT NULL,
    conversation_id text NOT NULL,
    goal text NOT NULL,
    status character varying(16) NOT NULL,
    progress character varying(240),
    rounds integer DEFAULT 0 NOT NULL,
    report text,
    error text,
    created_at timestamp with time zone NOT NULL,
    started_at timestamp with time zone,
    finished_at timestamp with time zone,
    delivered_at timestamp with time zone,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: parking_sessions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.parking_sessions (
    id character varying(64) NOT NULL,
    bot_id text NOT NULL,
    conversation_id text NOT NULL,
    phone character varying(32) NOT NULL,
    plate character varying(16),
    minutes integer NOT NULL,
    tarifa integer NOT NULL,
    price_cents integer NOT NULL,
    status character varying(24) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: payment_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.payment_items (
    payment_id text NOT NULL,
    quantity bigint NOT NULL,
    unit_amount_minor bigint NOT NULL,
    currency character varying(3) NOT NULL,
    name_snapshot text NOT NULL,
    retailer_id text NOT NULL,
    CONSTRAINT payment_items_amount_nonneg_chk CHECK ((unit_amount_minor >= 0)),
    CONSTRAINT payment_items_quantity_positive_chk CHECK ((quantity > 0))
);

--
-- Name: pending_ai_turns; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.pending_ai_turns (
    conversation_id text NOT NULL,
    bot_id text NOT NULL,
    first_seen_at timestamp with time zone NOT NULL,
    fire_at timestamp with time zone NOT NULL,
    revision bigint DEFAULT 1 NOT NULL,
    claimed_at timestamp with time zone
);

--
-- Name: pending_owner_actions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.pending_owner_actions (
    conversation_id text NOT NULL,
    tool character varying(64) NOT NULL,
    args_json text NOT NULL,
    summary text NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: referral_discounts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.referral_discounts (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    conversation_id character varying(64) NOT NULL,
    percent_off integer NOT NULL,
    reason character varying(32) NOT NULL,
    code character varying(48) NOT NULL,
    status character varying(16) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    applied_at timestamp with time zone,
    customer_notified_at timestamp with time zone,
    CONSTRAINT referral_discounts_percent_off_check CHECK (((percent_off >= 1) AND (percent_off <= 100)))
);

--
-- Name: referrals; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.referrals (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    referrer_conversation_id character varying(64) NOT NULL,
    referee_conversation_id character varying(64) NOT NULL,
    code_used character varying(32) NOT NULL,
    status character varying(32) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    completed_at timestamp with time zone,
    reminder_qualified_at timestamp with time zone
);

--
-- Name: sessions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sessions (
    id text NOT NULL,
    session_token character varying(191) NOT NULL,
    user_id text NOT NULL,
    expires timestamp with time zone NOT NULL
);

--
-- Name: spend_alerts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.spend_alerts (
    user_id text NOT NULL,
    kind character varying(16) NOT NULL,
    period character varying(10) NOT NULL,
    sent_at timestamp with time zone NOT NULL
);

--
-- Name: stripe_connected_accounts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.stripe_connected_accounts (
    user_id text NOT NULL,
    stripe_account_id character varying(191) NOT NULL,
    scope character varying(64) NOT NULL,
    livemode boolean NOT NULL,
    connected_at timestamp with time zone NOT NULL,
    deauthorized_at timestamp with time zone
);

--
-- Name: stripe_webhook_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.stripe_webhook_events (
    event_id character varying(191) NOT NULL,
    event_type character varying(127) NOT NULL,
    received_at timestamp with time zone NOT NULL,
    processed_at timestamp with time zone
);

--
-- Name: supervisor_briefs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.supervisor_briefs (
    bot_id text NOT NULL,
    local_date date NOT NULL,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: supervisor_state; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.supervisor_state (
    bot_id text NOT NULL,
    handoff_cursor_at timestamp with time zone NOT NULL,
    unanswered_cursor_at timestamp with time zone NOT NULL,
    payment_cursor_at timestamp with time zone NOT NULL,
    urgent_handoff_cursor_at timestamp with time zone NOT NULL,
    urgent_unanswered_cursor_at timestamp with time zone NOT NULL,
    last_urgent_email_at timestamp with time zone
);

--
-- Name: supervisor_wakes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.supervisor_wakes (
    id text NOT NULL,
    bot_id text NOT NULL,
    status character varying(16) NOT NULL,
    events jsonb NOT NULL,
    skip_reason character varying(64),
    local_date date NOT NULL,
    first_event_at timestamp with time zone NOT NULL,
    due_at timestamp with time zone NOT NULL,
    claimed_at timestamp with time zone,
    finished_at timestamp with time zone
);

--
-- Name: template_button_actions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.template_button_actions (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    template_name character varying(255) NOT NULL,
    button_index integer NOT NULL,
    action_type character varying(32) NOT NULL,
    action_param integer,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    CONSTRAINT template_button_actions_button_index_check CHECK ((button_index >= 0))
);

--
-- Name: template_header_images; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.template_header_images (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    template_name character varying(255) NOT NULL,
    storage_key character varying(512) NOT NULL,
    mime_type character varying(64) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

--
-- Name: usage_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.usage_events (
    id bigint NOT NULL,
    occurred_at timestamp with time zone NOT NULL,
    bot_id text,
    user_id text,
    feature character varying(32) NOT NULL,
    provider character varying(16) NOT NULL,
    model character varying(64) NOT NULL,
    input_tokens bigint DEFAULT 0 NOT NULL,
    output_tokens bigint DEFAULT 0 NOT NULL,
    cache_read_tokens bigint DEFAULT 0 NOT NULL,
    cache_write_tokens bigint DEFAULT 0 NOT NULL,
    web_searches integer DEFAULT 0 NOT NULL,
    units bigint DEFAULT 0 NOT NULL,
    cost_micros bigint DEFAULT 0 NOT NULL,
    estimated boolean DEFAULT false NOT NULL,
    paid_by character varying(16) DEFAULT 'PLATFORM'::character varying NOT NULL
);

--
-- Name: usage_events_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.usage_events_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

--
-- Name: usage_events_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.usage_events_id_seq OWNED BY public.usage_events.id;

--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id text NOT NULL,
    email character varying(191) NOT NULL,
    name text,
    password_hash character varying(191),
    email_verified_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    plan character varying(16) DEFAULT 'FREE'::character varying NOT NULL,
    spend_cap_micros bigint,
    platform_ai_grace_until timestamp with time zone
);

--
-- Name: verification_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.verification_tokens (
    identifier character varying(191) NOT NULL,
    token character varying(191) NOT NULL,
    expires timestamp with time zone NOT NULL
);

--
-- Name: voice_orders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.voice_orders (
    id text NOT NULL,
    client_order_id text NOT NULL,
    conversation_id text NOT NULL,
    payment_id text,
    item_count integer,
    total_minor bigint,
    currency character varying(3),
    sent_to_whatsapp boolean,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    completed_at timestamp with time zone,
    order_fingerprint text
);

--
-- Name: web_chat_messages; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.web_chat_messages (
    seq bigint NOT NULL,
    session_id text NOT NULL,
    bot_id text NOT NULL,
    direction character varying(8) NOT NULL,
    text text NOT NULL,
    forward_state character varying(8),
    forward_wamid character varying(255),
    created_at timestamp with time zone NOT NULL
);

--
-- Name: web_chat_messages_seq_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.web_chat_messages_seq_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

--
-- Name: web_chat_messages_seq_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.web_chat_messages_seq_seq OWNED BY public.web_chat_messages.seq;

--
-- Name: web_chat_sessions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.web_chat_sessions (
    id text NOT NULL,
    bot_id text NOT NULL,
    code character varying(8) NOT NULL,
    visitor_name character varying(60),
    context text,
    created_at timestamp with time zone NOT NULL,
    last_visitor_at timestamp with time zone NOT NULL,
    alerted_at timestamp with time zone,
    conversation_id text
);

--
-- Name: webhook_deliveries; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.webhook_deliveries (
    id character varying(64) NOT NULL,
    endpoint_id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    event_type character varying(32) NOT NULL,
    payload jsonb NOT NULL,
    status character varying(16) NOT NULL,
    attempt_count integer DEFAULT 0 NOT NULL,
    next_attempt_at timestamp with time zone NOT NULL,
    last_attempt_at timestamp with time zone,
    last_response_code integer,
    last_error text,
    created_at timestamp with time zone NOT NULL,
    delivered_at timestamp with time zone
);

--
-- Name: webhook_endpoints; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.webhook_endpoints (
    id character varying(64) NOT NULL,
    bot_id character varying(64) NOT NULL,
    url text NOT NULL,
    events jsonb DEFAULT '[]'::jsonb NOT NULL,
    signing_secret text NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    consecutive_failures integer DEFAULT 0 NOT NULL,
    last_success_at timestamp with time zone,
    last_failure_at timestamp with time zone,
    last_error text,
    auto_disabled_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL
);

--
-- Name: usage_events id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usage_events ALTER COLUMN id SET DEFAULT nextval('public.usage_events_id_seq'::regclass);

--
-- Name: web_chat_messages seq; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.web_chat_messages ALTER COLUMN seq SET DEFAULT nextval('public.web_chat_messages_seq_seq'::regclass);

--
-- Name: account_ai_keys account_ai_keys_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.account_ai_keys
    ADD CONSTRAINT account_ai_keys_pkey PRIMARY KEY (user_id, provider);

--
-- Name: account_subscriptions account_subscriptions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.account_subscriptions
    ADD CONSTRAINT account_subscriptions_pkey PRIMARY KEY (user_id);

--
-- Name: account_subscriptions account_subscriptions_stripe_subscription_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.account_subscriptions
    ADD CONSTRAINT account_subscriptions_stripe_subscription_id_key UNIQUE (stripe_subscription_id);

--
-- Name: account_usage_counters account_usage_counters_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.account_usage_counters
    ADD CONSTRAINT account_usage_counters_pkey PRIMARY KEY (user_id, period);

--
-- Name: accounts accounts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.accounts
    ADD CONSTRAINT accounts_pkey PRIMARY KEY (id);

--
-- Name: accounts accounts_provider_provider_account_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.accounts
    ADD CONSTRAINT accounts_provider_provider_account_id_key UNIQUE (provider, provider_account_id);

--
-- Name: announcement_schedules announcement_schedules_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.announcement_schedules
    ADD CONSTRAINT announcement_schedules_pkey PRIMARY KEY (id);

--
-- Name: api_idempotency_keys api_idempotency_keys_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_idempotency_keys
    ADD CONSTRAINT api_idempotency_keys_pkey PRIMARY KEY (bot_id, idem_key);

--
-- Name: api_keys api_keys_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_keys
    ADD CONSTRAINT api_keys_pkey PRIMARY KEY (id);

--
-- Name: appointments appointments_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.appointments
    ADD CONSTRAINT appointments_pkey PRIMARY KEY (id);

--
-- Name: assistant_proposals assistant_proposals_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.assistant_proposals
    ADD CONSTRAINT assistant_proposals_pkey PRIMARY KEY (id);

--
-- Name: automation_requests automation_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.automation_requests
    ADD CONSTRAINT automation_requests_pkey PRIMARY KEY (id);

--
-- Name: bot_admin_link_codes bot_admin_link_codes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_admin_link_codes
    ADD CONSTRAINT bot_admin_link_codes_pkey PRIMARY KEY (bot_id);

--
-- Name: bot_assets bot_assets_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_assets
    ADD CONSTRAINT bot_assets_pkey PRIMARY KEY (id);

--
-- Name: bot_contacts bot_contacts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_contacts
    ADD CONSTRAINT bot_contacts_pkey PRIMARY KEY (bot_id, phone);

--
-- Name: bot_knowledge_entries bot_knowledge_entries_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_knowledge_entries
    ADD CONSTRAINT bot_knowledge_entries_pkey PRIMARY KEY (id);

--
-- Name: bots bots_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bots
    ADD CONSTRAINT bots_pkey PRIMARY KEY (id);

--
-- Name: bots bots_whatsapp_instance_name_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bots
    ADD CONSTRAINT bots_whatsapp_instance_name_key UNIQUE (whatsapp_phone_number_id);

--
-- Name: broadcast_recipients broadcast_recipients_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.broadcast_recipients
    ADD CONSTRAINT broadcast_recipients_pkey PRIMARY KEY (id);

--
-- Name: broadcasts broadcasts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.broadcasts
    ADD CONSTRAINT broadcasts_pkey PRIMARY KEY (id);

--
-- Name: catalog_items catalog_assets_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.catalog_items
    ADD CONSTRAINT catalog_assets_pkey PRIMARY KEY (id);

--
-- Name: catalog_metadata catalog_metadata_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.catalog_metadata
    ADD CONSTRAINT catalog_metadata_pkey PRIMARY KEY (bot_asset_id);

--
-- Name: conversations conversations_bot_id_whatsapp_jid_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conversations
    ADD CONSTRAINT conversations_bot_id_whatsapp_jid_key UNIQUE (bot_id, whatsapp_jid);

--
-- Name: conversations conversations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conversations
    ADD CONSTRAINT conversations_pkey PRIMARY KEY (id);

--
-- Name: daily_manual_orders daily_manual_orders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_manual_orders
    ADD CONSTRAINT daily_manual_orders_pkey PRIMARY KEY (id);

--
-- Name: daily_order_batches daily_order_batches_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_order_batches
    ADD CONSTRAINT daily_order_batches_pkey PRIMARY KEY (id);

--
-- Name: daily_order_pledges daily_order_pledges_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_order_pledges
    ADD CONSTRAINT daily_order_pledges_pkey PRIMARY KEY (id);

--
-- Name: demo_requests demo_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.demo_requests
    ADD CONSTRAINT demo_requests_pkey PRIMARY KEY (id);

--
-- Name: document_metadata document_metadata_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.document_metadata
    ADD CONSTRAINT document_metadata_pkey PRIMARY KEY (bot_asset_id);

--
-- Name: instagram_posts instagram_posts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.instagram_posts
    ADD CONSTRAINT instagram_posts_pkey PRIMARY KEY (id);

--
-- Name: integrations integrations_bot_id_type_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.integrations
    ADD CONSTRAINT integrations_bot_id_type_key UNIQUE (bot_id, type);

--
-- Name: integrations integrations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.integrations
    ADD CONSTRAINT integrations_pkey PRIMARY KEY (id);

--
-- Name: messages messages_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.messages
    ADD CONSTRAINT messages_pkey PRIMARY KEY (id);

--
-- Name: monday_menu_vouchers monday_menu_vouchers_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.monday_menu_vouchers
    ADD CONSTRAINT monday_menu_vouchers_pkey PRIMARY KEY (id);

--
-- Name: one_shot_reminders one_shot_reminders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.one_shot_reminders
    ADD CONSTRAINT one_shot_reminders_pkey PRIMARY KEY (id);

--
-- Name: owner_action_log owner_action_log_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_action_log
    ADD CONSTRAINT owner_action_log_pkey PRIMARY KEY (id);

--
-- Name: owner_conversation_events owner_conversation_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_conversation_events
    ADD CONSTRAINT owner_conversation_events_pkey PRIMARY KEY (id);

--
-- Name: owner_sent_emails owner_sent_emails_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_sent_emails
    ADD CONSTRAINT owner_sent_emails_pkey PRIMARY KEY (message_id);

--
-- Name: owner_tasks owner_tasks_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_tasks
    ADD CONSTRAINT owner_tasks_pkey PRIMARY KEY (id);

--
-- Name: parking_sessions parking_sessions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.parking_sessions
    ADD CONSTRAINT parking_sessions_pkey PRIMARY KEY (id);

--
-- Name: payment_items payment_items_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payment_items
    ADD CONSTRAINT payment_items_pkey PRIMARY KEY (payment_id, retailer_id);

--
-- Name: payments payments_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_pkey PRIMARY KEY (id);

--
-- Name: payments payments_stripe_checkout_session_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_stripe_checkout_session_id_key UNIQUE (stripe_checkout_session_id);

--
-- Name: payments payments_stripe_payment_intent_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_stripe_payment_intent_id_key UNIQUE (stripe_payment_intent_id);

--
-- Name: pending_ai_turns pending_ai_turns_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.pending_ai_turns
    ADD CONSTRAINT pending_ai_turns_pkey PRIMARY KEY (conversation_id);

--
-- Name: pending_owner_actions pending_owner_actions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.pending_owner_actions
    ADD CONSTRAINT pending_owner_actions_pkey PRIMARY KEY (conversation_id);

--
-- Name: referral_discounts referral_discounts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referral_discounts
    ADD CONSTRAINT referral_discounts_pkey PRIMARY KEY (id);

--
-- Name: referrals referrals_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referrals
    ADD CONSTRAINT referrals_pkey PRIMARY KEY (id);

--
-- Name: sessions sessions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sessions
    ADD CONSTRAINT sessions_pkey PRIMARY KEY (id);

--
-- Name: sessions sessions_session_token_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sessions
    ADD CONSTRAINT sessions_session_token_key UNIQUE (session_token);

--
-- Name: spend_alerts spend_alerts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.spend_alerts
    ADD CONSTRAINT spend_alerts_pkey PRIMARY KEY (user_id, kind, period);

--
-- Name: stripe_connected_accounts stripe_connected_accounts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.stripe_connected_accounts
    ADD CONSTRAINT stripe_connected_accounts_pkey PRIMARY KEY (user_id);

--
-- Name: stripe_connected_accounts stripe_connected_accounts_stripe_account_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.stripe_connected_accounts
    ADD CONSTRAINT stripe_connected_accounts_stripe_account_id_key UNIQUE (stripe_account_id);

--
-- Name: stripe_webhook_events stripe_webhook_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.stripe_webhook_events
    ADD CONSTRAINT stripe_webhook_events_pkey PRIMARY KEY (event_id);

--
-- Name: supervisor_briefs supervisor_briefs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.supervisor_briefs
    ADD CONSTRAINT supervisor_briefs_pkey PRIMARY KEY (bot_id, local_date);

--
-- Name: supervisor_state supervisor_state_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.supervisor_state
    ADD CONSTRAINT supervisor_state_pkey PRIMARY KEY (bot_id);

--
-- Name: supervisor_wakes supervisor_wakes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.supervisor_wakes
    ADD CONSTRAINT supervisor_wakes_pkey PRIMARY KEY (id);

--
-- Name: template_button_actions template_button_actions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_button_actions
    ADD CONSTRAINT template_button_actions_pkey PRIMARY KEY (id);

--
-- Name: template_header_images template_header_images_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_header_images
    ADD CONSTRAINT template_header_images_pkey PRIMARY KEY (id);

--
-- Name: daily_order_batches uq_daily_order_batches_bot_date; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_order_batches
    ADD CONSTRAINT uq_daily_order_batches_bot_date UNIQUE (bot_id, service_date);

--
-- Name: daily_order_pledges uq_daily_order_pledges_bot_convo_date; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_order_pledges
    ADD CONSTRAINT uq_daily_order_pledges_bot_convo_date UNIQUE (bot_id, conversation_id, service_date);

--
-- Name: referrals uq_referrals_referee; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referrals
    ADD CONSTRAINT uq_referrals_referee UNIQUE (referee_conversation_id);

--
-- Name: template_button_actions uq_template_button_actions; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_button_actions
    ADD CONSTRAINT uq_template_button_actions UNIQUE (bot_id, template_name, button_index);

--
-- Name: template_header_images uq_template_header_images; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_header_images
    ADD CONSTRAINT uq_template_header_images UNIQUE (bot_id, template_name);

--
-- Name: usage_events usage_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usage_events
    ADD CONSTRAINT usage_events_pkey PRIMARY KEY (id);

--
-- Name: users users_email_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_email_key UNIQUE (email);

--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);

--
-- Name: verification_tokens verification_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.verification_tokens
    ADD CONSTRAINT verification_tokens_pkey PRIMARY KEY (identifier, token);

--
-- Name: verification_tokens verification_tokens_token_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.verification_tokens
    ADD CONSTRAINT verification_tokens_token_key UNIQUE (token);

--
-- Name: voice_calls voice_calls_external_call_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_calls
    ADD CONSTRAINT voice_calls_external_call_id_key UNIQUE (external_call_id);

--
-- Name: voice_calls voice_calls_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_calls
    ADD CONSTRAINT voice_calls_pkey PRIMARY KEY (id);

--
-- Name: voice_orders voice_orders_client_order_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_orders
    ADD CONSTRAINT voice_orders_client_order_id_key UNIQUE (client_order_id);

--
-- Name: voice_orders voice_orders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_orders
    ADD CONSTRAINT voice_orders_pkey PRIMARY KEY (id);

--
-- Name: web_chat_messages web_chat_messages_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.web_chat_messages
    ADD CONSTRAINT web_chat_messages_pkey PRIMARY KEY (seq);

--
-- Name: web_chat_sessions web_chat_sessions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.web_chat_sessions
    ADD CONSTRAINT web_chat_sessions_pkey PRIMARY KEY (id);

--
-- Name: webhook_deliveries webhook_deliveries_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.webhook_deliveries
    ADD CONSTRAINT webhook_deliveries_pkey PRIMARY KEY (id);

--
-- Name: webhook_endpoints webhook_endpoints_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.webhook_endpoints
    ADD CONSTRAINT webhook_endpoints_pkey PRIMARY KEY (id);

--
-- Name: idx_announcement_schedules_bot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_announcement_schedules_bot ON public.announcement_schedules USING btree (bot_id, created_at);

--
-- Name: idx_announcement_schedules_enabled; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_announcement_schedules_enabled ON public.announcement_schedules USING btree (enabled) WHERE enabled;

--
-- Name: idx_api_idempotency_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_api_idempotency_created ON public.api_idempotency_keys USING btree (created_at);

--
-- Name: idx_api_keys_bot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_api_keys_bot ON public.api_keys USING btree (bot_id);

--
-- Name: idx_api_keys_hash; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX idx_api_keys_hash ON public.api_keys USING btree (key_hash);

--
-- Name: idx_appointments_conversation; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_appointments_conversation ON public.appointments USING btree (conversation_id);

--
-- Name: idx_appointments_pending; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_appointments_pending ON public.appointments USING btree (appointment_at) WHERE ((status)::text = 'SCHEDULED'::text);

--
-- Name: idx_assistant_proposals_expiry; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_assistant_proposals_expiry ON public.assistant_proposals USING btree (expires_at) WHERE ((status)::text = 'PENDING'::text);

--
-- Name: idx_assistant_proposals_thread; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_assistant_proposals_thread ON public.assistant_proposals USING btree (owner_conversation_id, created_at DESC);

--
-- Name: idx_automation_requests_bot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_automation_requests_bot ON public.automation_requests USING btree (bot_id);

--
-- Name: idx_automation_requests_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_automation_requests_status ON public.automation_requests USING btree (status);

--
-- Name: idx_bot_admin_link_codes_code; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bot_admin_link_codes_code ON public.bot_admin_link_codes USING btree (code);

--
-- Name: idx_bot_admin_link_codes_confirm_token; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bot_admin_link_codes_confirm_token ON public.bot_admin_link_codes USING btree (confirm_token_hash);

--
-- Name: idx_bot_assets_bot_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bot_assets_bot_created ON public.bot_assets USING btree (bot_id, created_at DESC);

--
-- Name: idx_bot_assets_bot_type; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bot_assets_bot_type ON public.bot_assets USING btree (bot_id, asset_type);

--
-- Name: idx_bot_assets_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bot_assets_user_id ON public.bot_assets USING btree (user_id);

--
-- Name: idx_bot_contacts_muted; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bot_contacts_muted ON public.bot_contacts USING btree (bot_id) WHERE muted;

--
-- Name: idx_bot_knowledge_entries_bot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bot_knowledge_entries_bot ON public.bot_knowledge_entries USING btree (bot_id, created_at);

--
-- Name: idx_bots_daily_reminder_enabled; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bots_daily_reminder_enabled ON public.bots USING btree (id) WHERE (daily_reminder_enabled = true);

--
-- Name: idx_bots_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bots_user_id ON public.bots USING btree (user_id);

--
-- Name: idx_bots_voicemail_pending; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bots_voicemail_pending ON public.bots USING btree (voicemail_requested_at) WHERE ((voicemail_status)::text = ANY ((ARRAY['PENDING'::character varying, 'DISABLING'::character varying])::text[]));

--
-- Name: idx_bots_website_pending; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_bots_website_pending ON public.bots USING btree (website_fetch_requested_at) WHERE ((website_knowledge_status)::text = 'PENDING'::text);

--
-- Name: idx_broadcast_recipients_broadcast; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_broadcast_recipients_broadcast ON public.broadcast_recipients USING btree (broadcast_id);

--
-- Name: idx_broadcast_recipients_wamid; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_broadcast_recipients_wamid ON public.broadcast_recipients USING btree (waba_message_id);

--
-- Name: idx_broadcasts_bot_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_broadcasts_bot_created ON public.broadcasts USING btree (bot_id, created_at DESC);

--
-- Name: idx_catalog_items_bot_asset_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_catalog_items_bot_asset_created ON public.catalog_items USING btree (bot_asset_id, created_at DESC);

--
-- Name: idx_catalog_items_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_catalog_items_user_id ON public.catalog_items USING btree (user_id);

--
-- Name: idx_catalog_metadata_meta_catalog_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_catalog_metadata_meta_catalog_id ON public.catalog_metadata USING btree (meta_catalog_id);

--
-- Name: idx_conversations_bot_kind; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_conversations_bot_kind ON public.conversations USING btree (bot_id, kind);

--
-- Name: idx_conversations_daily_reminder_opt_in; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_conversations_daily_reminder_opt_in ON public.conversations USING btree (bot_id) WHERE (daily_reminder_opt_in = true);

--
-- Name: idx_daily_manual_orders_bot_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_daily_manual_orders_bot_date ON public.daily_manual_orders USING btree (bot_id, service_date);

--
-- Name: idx_daily_order_pledges_bot_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_daily_order_pledges_bot_date ON public.daily_order_pledges USING btree (bot_id, service_date);

--
-- Name: idx_instagram_posts_bot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_instagram_posts_bot ON public.instagram_posts USING btree (bot_id, created_at DESC);

--
-- Name: idx_instagram_posts_due; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_instagram_posts_due ON public.instagram_posts USING btree (scheduled_at) WHERE ((status)::text = 'SCHEDULED'::text);

--
-- Name: idx_messages_conversation_id_created_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_messages_conversation_id_created_at ON public.messages USING btree (conversation_id, created_at);

--
-- Name: idx_messages_waba_message_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_messages_waba_message_id ON public.messages USING btree (waba_message_id);

--
-- Name: idx_monday_menu_vouchers_referrer; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_monday_menu_vouchers_referrer ON public.monday_menu_vouchers USING btree (referrer_conversation_id);

--
-- Name: idx_one_shot_reminders_conversation; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_one_shot_reminders_conversation ON public.one_shot_reminders USING btree (conversation_id);

--
-- Name: idx_one_shot_reminders_pending; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_one_shot_reminders_pending ON public.one_shot_reminders USING btree (fire_at) WHERE (fired_at IS NULL);

--
-- Name: idx_owner_action_log_conversation; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_owner_action_log_conversation ON public.owner_action_log USING btree (conversation_id, settled_at DESC);

--
-- Name: idx_owner_action_log_target; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_owner_action_log_target ON public.owner_action_log USING btree (target_conversation_id) WHERE (target_conversation_id IS NOT NULL);

--
-- Name: idx_owner_conversation_events_bot_recent; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_owner_conversation_events_bot_recent ON public.owner_conversation_events USING btree (bot_id, occurred_at DESC);

--
-- Name: idx_owner_conversation_events_pending; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_owner_conversation_events_pending ON public.owner_conversation_events USING btree (bot_id, occurred_at) WHERE (notified_at IS NULL);

--
-- Name: idx_owner_sent_emails_bot_unreplied; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_owner_sent_emails_bot_unreplied ON public.owner_sent_emails USING btree (bot_id, sent_at) WHERE (replied_at IS NULL);

--
-- Name: idx_owner_sent_emails_conversation_unnotified; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_owner_sent_emails_conversation_unnotified ON public.owner_sent_emails USING btree (conversation_id) WHERE ((replied_at IS NOT NULL) AND (notified_at IS NULL));

--
-- Name: idx_parking_sessions_bot_phone; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_parking_sessions_bot_phone ON public.parking_sessions USING btree (bot_id, phone, created_at DESC);

--
-- Name: idx_parking_sessions_plate; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_parking_sessions_plate ON public.parking_sessions USING btree (plate) WHERE (plate IS NOT NULL);

--
-- Name: idx_payments_bot_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_bot_created ON public.payments USING btree (bot_id, created_at DESC);

--
-- Name: idx_payments_conversation_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_conversation_status ON public.payments USING btree (conversation_id, status);

--
-- Name: idx_payments_daily_order_pledge; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_daily_order_pledge ON public.payments USING btree (daily_order_pledge_id) WHERE (daily_order_pledge_id IS NOT NULL);

--
-- Name: idx_payments_owner_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_payments_owner_created ON public.payments USING btree (owner_user_id, created_at DESC);

--
-- Name: idx_pending_ai_turns_fire_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_pending_ai_turns_fire_at ON public.pending_ai_turns USING btree (fire_at);

--
-- Name: idx_referral_discounts_conversation; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_referral_discounts_conversation ON public.referral_discounts USING btree (conversation_id);

--
-- Name: idx_referrals_referrer; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_referrals_referrer ON public.referrals USING btree (referrer_conversation_id);

--
-- Name: idx_referrals_referrer_reminder_qualified; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_referrals_referrer_reminder_qualified ON public.referrals USING btree (referrer_conversation_id) WHERE (reminder_qualified_at IS NOT NULL);

--
-- Name: idx_stripe_connected_accounts_active; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_stripe_connected_accounts_active ON public.stripe_connected_accounts USING btree (user_id) WHERE (deauthorized_at IS NULL);

--
-- Name: idx_stripe_webhook_events_unprocessed; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_stripe_webhook_events_unprocessed ON public.stripe_webhook_events USING btree (received_at) WHERE (processed_at IS NULL);

--
-- Name: idx_supervisor_wakes_bot_day; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_supervisor_wakes_bot_day ON public.supervisor_wakes USING btree (bot_id, local_date);

--
-- Name: idx_template_button_actions_bot_template; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_template_button_actions_bot_template ON public.template_button_actions USING btree (bot_id, template_name);

--
-- Name: idx_usage_events_occurred_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_usage_events_occurred_at ON public.usage_events USING btree (occurred_at);

--
-- Name: idx_usage_events_user_occurred_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_usage_events_user_occurred_at ON public.usage_events USING btree (user_id, occurred_at);

--
-- Name: idx_voice_calls_conversation; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_voice_calls_conversation ON public.voice_calls USING btree (conversation_id, started_at DESC);

--
-- Name: idx_voice_orders_conversation; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_voice_orders_conversation ON public.voice_orders USING btree (conversation_id, created_at DESC);

--
-- Name: idx_voice_orders_replay; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_voice_orders_replay ON public.voice_orders USING btree (conversation_id, order_fingerprint, created_at DESC);

--
-- Name: idx_webhook_deliveries_due; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_webhook_deliveries_due ON public.webhook_deliveries USING btree (next_attempt_at) WHERE ((status)::text = 'PENDING'::text);

--
-- Name: idx_webhook_deliveries_endpoint; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_webhook_deliveries_endpoint ON public.webhook_deliveries USING btree (endpoint_id, created_at DESC);

--
-- Name: idx_webhook_endpoints_bot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_webhook_endpoints_bot ON public.webhook_endpoints USING btree (bot_id);

--
-- Name: owner_tasks_conversation_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX owner_tasks_conversation_created ON public.owner_tasks USING btree (conversation_id, created_at DESC);

--
-- Name: owner_tasks_one_active_per_thread; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX owner_tasks_one_active_per_thread ON public.owner_tasks USING btree (conversation_id) WHERE ((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying])::text[]));

--
-- Name: owner_tasks_status_updated; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX owner_tasks_status_updated ON public.owner_tasks USING btree (status, updated_at);

--
-- Name: uq_bot_assets_one_catalog_per_bot; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_bot_assets_one_catalog_per_bot ON public.bot_assets USING btree (bot_id) WHERE ((asset_type)::text = 'CATALOG'::text);

--
-- Name: uq_conversations_bot_referral_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_conversations_bot_referral_code ON public.conversations USING btree (bot_id, referral_code) WHERE (referral_code IS NOT NULL);

--
-- Name: uq_referral_discounts_pending; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_referral_discounts_pending ON public.referral_discounts USING btree (conversation_id) WHERE ((status)::text = 'PENDING'::text);

--
-- Name: uq_supervisor_wakes_collecting; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_supervisor_wakes_collecting ON public.supervisor_wakes USING btree (bot_id) WHERE ((status)::text = 'COLLECTING'::text);

--
-- Name: ux_bots_instagram_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_bots_instagram_user_id ON public.bots USING btree (instagram_user_id) WHERE (instagram_user_id IS NOT NULL);

--
-- Name: web_chat_messages_bot_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX web_chat_messages_bot_created ON public.web_chat_messages USING btree (bot_id, created_at) WHERE ((direction)::text = 'VISITOR'::text);

--
-- Name: web_chat_messages_bot_held; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX web_chat_messages_bot_held ON public.web_chat_messages USING btree (bot_id, seq) WHERE ((forward_state)::text = 'HELD'::text);

--
-- Name: web_chat_messages_bot_wamid; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX web_chat_messages_bot_wamid ON public.web_chat_messages USING btree (bot_id, forward_wamid) WHERE (forward_wamid IS NOT NULL);

--
-- Name: web_chat_messages_session_seq; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX web_chat_messages_session_seq ON public.web_chat_messages USING btree (session_id, seq);

--
-- Name: web_chat_sessions_bot_code; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX web_chat_sessions_bot_code ON public.web_chat_sessions USING btree (bot_id, code, created_at DESC);

--
-- Name: account_ai_keys account_ai_keys_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.account_ai_keys
    ADD CONSTRAINT account_ai_keys_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: account_subscriptions account_subscriptions_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.account_subscriptions
    ADD CONSTRAINT account_subscriptions_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: account_usage_counters account_usage_counters_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.account_usage_counters
    ADD CONSTRAINT account_usage_counters_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: accounts accounts_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.accounts
    ADD CONSTRAINT accounts_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: announcement_schedules announcement_schedules_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.announcement_schedules
    ADD CONSTRAINT announcement_schedules_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: api_idempotency_keys api_idempotency_keys_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_idempotency_keys
    ADD CONSTRAINT api_idempotency_keys_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: api_keys api_keys_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_keys
    ADD CONSTRAINT api_keys_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: appointments appointments_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.appointments
    ADD CONSTRAINT appointments_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: appointments appointments_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.appointments
    ADD CONSTRAINT appointments_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: assistant_proposals assistant_proposals_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.assistant_proposals
    ADD CONSTRAINT assistant_proposals_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: assistant_proposals assistant_proposals_owner_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.assistant_proposals
    ADD CONSTRAINT assistant_proposals_owner_conversation_id_fkey FOREIGN KEY (owner_conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: bot_admin_link_codes bot_admin_link_codes_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_admin_link_codes
    ADD CONSTRAINT bot_admin_link_codes_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: bot_assets bot_assets_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_assets
    ADD CONSTRAINT bot_assets_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: bot_assets bot_assets_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_assets
    ADD CONSTRAINT bot_assets_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: bot_contacts bot_contacts_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_contacts
    ADD CONSTRAINT bot_contacts_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: bot_knowledge_entries bot_knowledge_entries_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bot_knowledge_entries
    ADD CONSTRAINT bot_knowledge_entries_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: bots bots_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.bots
    ADD CONSTRAINT bots_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: broadcast_recipients broadcast_recipients_broadcast_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.broadcast_recipients
    ADD CONSTRAINT broadcast_recipients_broadcast_id_fkey FOREIGN KEY (broadcast_id) REFERENCES public.broadcasts(id) ON DELETE CASCADE;

--
-- Name: broadcasts broadcasts_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.broadcasts
    ADD CONSTRAINT broadcasts_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: catalog_items catalog_assets_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.catalog_items
    ADD CONSTRAINT catalog_assets_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: catalog_items catalog_items_bot_asset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.catalog_items
    ADD CONSTRAINT catalog_items_bot_asset_id_fkey FOREIGN KEY (bot_asset_id) REFERENCES public.bot_assets(id) ON DELETE CASCADE;

--
-- Name: catalog_metadata catalog_metadata_bot_asset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.catalog_metadata
    ADD CONSTRAINT catalog_metadata_bot_asset_id_fkey FOREIGN KEY (bot_asset_id) REFERENCES public.bot_assets(id) ON DELETE CASCADE;

--
-- Name: conversations conversations_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conversations
    ADD CONSTRAINT conversations_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: daily_manual_orders daily_manual_orders_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_manual_orders
    ADD CONSTRAINT daily_manual_orders_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: daily_order_batches daily_order_batches_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_order_batches
    ADD CONSTRAINT daily_order_batches_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: daily_order_pledges daily_order_pledges_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_order_pledges
    ADD CONSTRAINT daily_order_pledges_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: daily_order_pledges daily_order_pledges_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_order_pledges
    ADD CONSTRAINT daily_order_pledges_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: document_metadata document_metadata_bot_asset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.document_metadata
    ADD CONSTRAINT document_metadata_bot_asset_id_fkey FOREIGN KEY (bot_asset_id) REFERENCES public.bot_assets(id) ON DELETE CASCADE;

--
-- Name: instagram_posts instagram_posts_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.instagram_posts
    ADD CONSTRAINT instagram_posts_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: integrations integrations_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.integrations
    ADD CONSTRAINT integrations_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: messages messages_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.messages
    ADD CONSTRAINT messages_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: monday_menu_vouchers monday_menu_vouchers_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.monday_menu_vouchers
    ADD CONSTRAINT monday_menu_vouchers_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: monday_menu_vouchers monday_menu_vouchers_referrer_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.monday_menu_vouchers
    ADD CONSTRAINT monday_menu_vouchers_referrer_conversation_id_fkey FOREIGN KEY (referrer_conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: one_shot_reminders one_shot_reminders_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.one_shot_reminders
    ADD CONSTRAINT one_shot_reminders_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: owner_action_log owner_action_log_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_action_log
    ADD CONSTRAINT owner_action_log_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: owner_action_log owner_action_log_target_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_action_log
    ADD CONSTRAINT owner_action_log_target_conversation_id_fkey FOREIGN KEY (target_conversation_id) REFERENCES public.conversations(id) ON DELETE SET NULL;

--
-- Name: owner_conversation_events owner_conversation_events_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_conversation_events
    ADD CONSTRAINT owner_conversation_events_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: owner_conversation_events owner_conversation_events_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_conversation_events
    ADD CONSTRAINT owner_conversation_events_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: owner_sent_emails owner_sent_emails_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_sent_emails
    ADD CONSTRAINT owner_sent_emails_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: owner_sent_emails owner_sent_emails_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_sent_emails
    ADD CONSTRAINT owner_sent_emails_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: owner_tasks owner_tasks_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_tasks
    ADD CONSTRAINT owner_tasks_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: owner_tasks owner_tasks_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.owner_tasks
    ADD CONSTRAINT owner_tasks_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: parking_sessions parking_sessions_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.parking_sessions
    ADD CONSTRAINT parking_sessions_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: parking_sessions parking_sessions_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.parking_sessions
    ADD CONSTRAINT parking_sessions_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: payment_items payment_items_payment_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payment_items
    ADD CONSTRAINT payment_items_payment_id_fkey FOREIGN KEY (payment_id) REFERENCES public.payments(id) ON DELETE CASCADE;

--
-- Name: payments payments_bot_asset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_bot_asset_id_fkey FOREIGN KEY (bot_asset_id) REFERENCES public.bot_assets(id) ON DELETE RESTRICT;

--
-- Name: payments payments_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: payments payments_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: payments payments_daily_order_pledge_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_daily_order_pledge_id_fkey FOREIGN KEY (daily_order_pledge_id) REFERENCES public.daily_order_pledges(id) ON DELETE SET NULL;

--
-- Name: payments payments_owner_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_owner_user_id_fkey FOREIGN KEY (owner_user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: pending_ai_turns pending_ai_turns_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.pending_ai_turns
    ADD CONSTRAINT pending_ai_turns_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: pending_ai_turns pending_ai_turns_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.pending_ai_turns
    ADD CONSTRAINT pending_ai_turns_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: pending_owner_actions pending_owner_actions_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.pending_owner_actions
    ADD CONSTRAINT pending_owner_actions_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: referral_discounts referral_discounts_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referral_discounts
    ADD CONSTRAINT referral_discounts_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: referral_discounts referral_discounts_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referral_discounts
    ADD CONSTRAINT referral_discounts_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: referrals referrals_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referrals
    ADD CONSTRAINT referrals_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: referrals referrals_referee_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referrals
    ADD CONSTRAINT referrals_referee_conversation_id_fkey FOREIGN KEY (referee_conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: referrals referrals_referrer_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.referrals
    ADD CONSTRAINT referrals_referrer_conversation_id_fkey FOREIGN KEY (referrer_conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: sessions sessions_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sessions
    ADD CONSTRAINT sessions_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: stripe_connected_accounts stripe_connected_accounts_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.stripe_connected_accounts
    ADD CONSTRAINT stripe_connected_accounts_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;

--
-- Name: supervisor_briefs supervisor_briefs_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.supervisor_briefs
    ADD CONSTRAINT supervisor_briefs_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: supervisor_state supervisor_state_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.supervisor_state
    ADD CONSTRAINT supervisor_state_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: supervisor_wakes supervisor_wakes_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.supervisor_wakes
    ADD CONSTRAINT supervisor_wakes_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: template_button_actions template_button_actions_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_button_actions
    ADD CONSTRAINT template_button_actions_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: template_header_images template_header_images_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.template_header_images
    ADD CONSTRAINT template_header_images_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: voice_calls voice_calls_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_calls
    ADD CONSTRAINT voice_calls_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: voice_calls voice_calls_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_calls
    ADD CONSTRAINT voice_calls_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: voice_orders voice_orders_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_orders
    ADD CONSTRAINT voice_orders_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE CASCADE;

--
-- Name: voice_orders voice_orders_payment_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.voice_orders
    ADD CONSTRAINT voice_orders_payment_id_fkey FOREIGN KEY (payment_id) REFERENCES public.payments(id) ON DELETE SET NULL;

--
-- Name: web_chat_messages web_chat_messages_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.web_chat_messages
    ADD CONSTRAINT web_chat_messages_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: web_chat_messages web_chat_messages_session_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.web_chat_messages
    ADD CONSTRAINT web_chat_messages_session_id_fkey FOREIGN KEY (session_id) REFERENCES public.web_chat_sessions(id) ON DELETE CASCADE;

--
-- Name: web_chat_sessions web_chat_sessions_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.web_chat_sessions
    ADD CONSTRAINT web_chat_sessions_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: web_chat_sessions web_chat_sessions_conversation_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.web_chat_sessions
    ADD CONSTRAINT web_chat_sessions_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES public.conversations(id) ON DELETE SET NULL;

--
-- Name: webhook_deliveries webhook_deliveries_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.webhook_deliveries
    ADD CONSTRAINT webhook_deliveries_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- Name: webhook_deliveries webhook_deliveries_endpoint_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.webhook_deliveries
    ADD CONSTRAINT webhook_deliveries_endpoint_id_fkey FOREIGN KEY (endpoint_id) REFERENCES public.webhook_endpoints(id) ON DELETE CASCADE;

--
-- Name: webhook_endpoints webhook_endpoints_bot_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.webhook_endpoints
    ADD CONSTRAINT webhook_endpoints_bot_id_fkey FOREIGN KEY (bot_id) REFERENCES public.bots(id) ON DELETE CASCADE;

--
-- PostgreSQL database dump complete
--
