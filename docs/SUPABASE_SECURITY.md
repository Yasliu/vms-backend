# Locking down a Supabase database

Supabase publishes every table in the `public` schema through an automatic REST API (PostgREST). Anyone who has the project URL and the public `anon` key can read and write a table there unless **Row Level Security (RLS)** is on. The Table Editor flags such tables as **UNRESTRICTED**.

This backend never uses that API. It connects straight to Postgres as the `postgres` role, which bypasses RLS, so turning RLS on (with no policies) blocks the REST API completely and changes nothing for the backend. Tables created by Hibernate (`JPA_DDL_AUTO=update`) start unrestricted, so the script also covers tables created later.

## Run once

Supabase dashboard → **SQL Editor** → paste and run:

```sql
-- 1. Row Level Security on every existing table in public (no policies = the REST API gets nothing).
DO $$
DECLARE t record;
BEGIN
  FOR t IN SELECT tablename FROM pg_tables WHERE schemaname = 'public' LOOP
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', t.tablename);
  END LOOP;
END $$;

-- 2. Defence in depth: the API roles get no privileges on our tables, now or for future ones.
REVOKE ALL ON ALL TABLES    IN SCHEMA public FROM anon, authenticated;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM anon, authenticated;
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES    FROM anon, authenticated;
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM anon, authenticated;

-- 3. Any table created in public from now on (for example by Hibernate) gets RLS automatically.
CREATE OR REPLACE FUNCTION public.rls_auto_enable() RETURNS event_trigger
LANGUAGE plpgsql AS $$
DECLARE cmd record;
BEGIN
  FOR cmd IN
    SELECT * FROM pg_event_trigger_ddl_commands()
    WHERE command_tag IN ('CREATE TABLE', 'CREATE TABLE AS', 'SELECT INTO') AND schema_name = 'public'
  LOOP
    EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', cmd.object_identity);
  END LOOP;
END $$;
REVOKE ALL ON FUNCTION public.rls_auto_enable() FROM PUBLIC, anon, authenticated;

DROP EVENT TRIGGER IF EXISTS ensure_rls;
CREATE EVENT TRIGGER ensure_rls ON ddl_command_end
  WHEN TAG IN ('CREATE TABLE', 'CREATE TABLE AS', 'SELECT INTO')
  EXECUTE FUNCTION public.rls_auto_enable();
```

## Check

```sql
SELECT tablename, rowsecurity FROM pg_tables WHERE schemaname = 'public' ORDER BY 1;
```

Every row must say `true`, and the Table Editor should no longer show UNRESTRICTED. To prove the API is closed, call it with your `anon` key; it should return `[]` or a permission error, never rows:

```bash
curl "https://<project-ref>.supabase.co/rest/v1/app_users?select=*" -H "apikey: <anon key>"
```

Run the check again after the backend has created new tables for the first time (`drivers`, `vehicle_documents`, `vehicle_document_files`, `maintenance_records`, `vehicle_assignments`). If part B (the trigger) was run before that deploy they are protected automatically; if not, run part A again. The document files are in `vehicle_document_files`, so this table in particular must show `true`.

## Also

- If the `anon` key was ever public and the tables were unrestricted, treat the data as exposed: rotate `JWT_SECRET` (this signs everyone out) and consider the stored password hashes seen; admins should choose new passwords.
- In **Project Settings → Data API** you can switch the Data API off entirely, since nothing here uses it.
- Free projects pause after about a week without database traffic; the backend then fails at startup with `tenant/user ... not found` until the project is resumed.
