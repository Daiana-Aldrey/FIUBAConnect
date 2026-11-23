UPDATE activity_log al
SET metadata = jsonb_set(al.metadata, '{target_user_id}', to_jsonb(cr.from_user_id))
FROM connection_requests cr
WHERE al.action_type IN ('CONNECTION_ACCEPTED', 'CONNECTION_REJECTED')
  AND al.target_id = cr.id
  AND (al.metadata->>'target_user_id')::bigint = al.user_id;
