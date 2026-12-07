-- Personal profile of any authenticated user (contact details + photo). Keyed by Keycloak preferred_username.
CREATE TABLE user_profiles (
    username varchar(120) PRIMARY KEY,
    display_name varchar(120),
    phone varchar(40),
    job_title varchar(120),
    contact_email varchar(255),
    photo bytea,
    photo_content_type varchar(40),
    updated_at timestamp with time zone NOT NULL
);
