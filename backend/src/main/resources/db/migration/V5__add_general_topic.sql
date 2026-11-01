INSERT INTO topics (subject_code, name, position)
SELECT fs.code, 'General', 0
FROM forum_subjects fs
WHERE NOT EXISTS (
    SELECT 1
    FROM topics t
    WHERE t.subject_code = fs.code
      AND t.name = 'General'
);
