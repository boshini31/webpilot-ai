CREATE TABLE app_info (
    id          BIGSERIAL PRIMARY KEY,
    app_name    VARCHAR(100) NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

INSERT INTO app_info (app_name) VALUES ('WebPilot AI');