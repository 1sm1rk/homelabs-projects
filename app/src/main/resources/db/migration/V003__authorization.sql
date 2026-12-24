-- Who may see and change what: an admin flag per user, user groups, and one grant
-- per project and principal (a user XOR a group) with a level of read or write.
ALTER TABLE app_user ADD COLUMN is_admin BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE user_group (
    id         UUID        PRIMARY KEY,
    name       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX user_group_name_key ON user_group (lower(name));

CREATE TABLE user_group_member (
    group_id UUID NOT NULL REFERENCES user_group (id) ON DELETE CASCADE,
    user_sub TEXT NOT NULL REFERENCES app_user (sub) ON DELETE CASCADE,
    PRIMARY KEY (group_id, user_sub)
);
CREATE INDEX user_group_member_user_idx ON user_group_member (user_sub);

CREATE TABLE project_grant (
    project_id UUID NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    user_sub   TEXT REFERENCES app_user (sub) ON DELETE CASCADE,
    group_id   UUID REFERENCES user_group (id) ON DELETE CASCADE,
    level      TEXT NOT NULL CHECK (level IN ('read', 'write')),
    CHECK (num_nonnulls(user_sub, group_id) = 1),
    CONSTRAINT project_grant_user_key UNIQUE (project_id, user_sub),
    CONSTRAINT project_grant_group_key UNIQUE (project_id, group_id)
);
CREATE INDEX project_grant_user_idx ON project_grant (user_sub);
CREATE INDEX project_grant_group_idx ON project_grant (group_id);
