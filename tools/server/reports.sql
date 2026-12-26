-- "Send report" straight from the TV, the phone and the PC (the owner, 2026-12-25).
-- Run once in Lumen's Supabase project (SQL Editor). The GitHub key is NOT here: it is kept in Vault under the name
-- lumen_github_issues (a fine-grained token, only Faker-SD/lumen-tv, only Issues: read and write).
-- The apps call lumen_report with the signed-in account; only this function reads the key. Safe to run again.

create extension if not exists http with schema extensions;

-- who sent and when, to hold back a flood; no app can read or write it
create table if not exists public.lumen_report_log (
  user_id uuid not null,
  at timestamptz not null default now()
);
alter table public.lumen_report_log enable row level security;
revoke all on public.lumen_report_log from public, anon, authenticated;

create or replace function public.lumen_report(app text, title text, body text)
returns integer
language plpgsql
security definer
set search_path = pg_catalog, extensions
as $$
declare
  me uuid := auth.uid();
  code text := left(md5(me::text), 8);
  -- the owner's own account, on any of his devices: no limit (his ask, 2026-12-25)
  owner boolean := code = '7a8957ad';
  key text;
  answer extensions.http_response;
begin
  if me is null then raise exception 'sign in first'; end if;
  if app is null or app not in ('TV', 'Phone', 'PC') then raise exception 'unknown app'; end if;
  if coalesce(length(body), 0) not between 1 and 60000 then raise exception 'too long'; end if;

  -- anyone else: 3 a day each, 20 a day among them all
  if not owner then
    perform pg_advisory_xact_lock(hashtext('lumen_report'));
    delete from public.lumen_report_log l where l.at < now() - interval '1 day';
    if (select count(*) from public.lumen_report_log l where l.user_id = me) >= 3
       or (select count(*) from public.lumen_report_log) >= 20 then
      raise exception 'too many today';
    end if;
  end if;

  select s.decrypted_secret into key from vault.decrypted_secrets s where s.name = 'lumen_github_issues' limit 1;
  if key is null then raise exception 'not set up'; end if;

  perform http_set_curlopt('CURLOPT_TIMEOUT_MS', '12000');
  -- the title says which account it came from, as a code only this server writes; no @ in it calls anyone on GitHub
  select * into answer from http((
    'POST',
    'https://api.github.com/repos/Faker-SD/lumen-tv/issues',
    array[
      http_header('Authorization', 'Bearer ' || trim(key)),
      http_header('Accept', 'application/vnd.github+json'),
      http_header('User-Agent', 'Lumen')
    ],
    'application/json',
    json_build_object(
      'title', app || ' report [' || code || ']: ' ||
        replace(left(regexp_replace(coalesce(title, ''), '\s+', ' ', 'g'), 120), '@', '(at)'),
      'body', replace(body, '@', '@' || chr(8203))
    )::text
  )::http_request);
  if answer.status <> 201 then raise exception 'github said %', answer.status; end if;

  if not owner then insert into public.lumen_report_log (user_id) values (me); end if;
  return (answer.content::json ->> 'number')::integer;
end
$$;

revoke all on function public.lumen_report(text, text, text) from public, anon;
grant execute on function public.lumen_report(text, text, text) to authenticated;
