ALTER TABLE rooms
    ADD CONSTRAINT rooms_name_trimmed_check CHECK (name = btrim(name));
