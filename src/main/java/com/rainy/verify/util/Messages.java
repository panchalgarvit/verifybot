package com.rainy.verify.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

public final class Messages {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Messages() {}

    public static Component parse(String raw) {
        return MM.deserialize(raw == null ? "" : raw);
    }

    public static Component parse(String raw, String key, String value) {
        return MM.deserialize(raw == null ? "" : raw, Placeholder.unparsed(key, value == null ? "" : value));
    }

    public static Component parse(String raw, TagResolver... resolvers) {
        return MM.deserialize(raw == null ? "" : raw, resolvers);
    }
}
