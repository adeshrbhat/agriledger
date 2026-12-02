SELECT setval(pg_get_serial_sequence('farms','id'), greatest(1,coalesce(max(id),1)), true)
FROM farms;
