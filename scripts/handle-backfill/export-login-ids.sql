-- Run against the Auth MySQL database. Lists every account so the backfill can tell
-- social accounts (login_id NULL) from accounts missing in the export.
SELECT a.uuid, lc.login_id
FROM account a
LEFT JOIN login_credential lc ON lc.account_id = a.id;
