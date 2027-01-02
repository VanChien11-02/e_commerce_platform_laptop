-- Đăng ký nhận ưu đãi cuối tuần từ chân trang cửa hàng (public POST, admin GET)
CREATE TABLE newsletter_subscriptions (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    subscribed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX newsletter_subscriptions_email_ci
    ON newsletter_subscriptions (lower(btrim(email)));
