-- Run once against the Smart HMS database before deploying doctor approval workflow.
ALTER TABLE users
    MODIFY COLUMN status ENUM('ACTIVE','INACTIVE','PENDING_APPROVAL') NOT NULL DEFAULT 'ACTIVE';
