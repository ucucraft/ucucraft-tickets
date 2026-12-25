package com.ucucraft.tickets.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Loads a language file from lang/&lt;language&gt;.yml (MiniMessage) and turns keyed strings into
 * Adventure components. Every user-facing string lives here. Placeholder values are inserted as
 * plain text, so player-written ticket text cannot add formatting; only {@code status}, which comes
 * from the language file itself, is parsed. Keys missing from the server copy are added on load,
 * and values still in the old format ({@code &} colour codes or {@code {placeholder}}) are replaced
 * by the bundled text, after the old file is kept as a backup.
 */
public class Messages {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final java.util.Set<String> PARSED = java.util.Set.of("status");
    /** Old-format text: legacy colour codes or {placeholder}s, which MiniMessage shows raw. */
    private static final java.util.regex.Pattern LEGACY =
            java.util.regex.Pattern.compile("[&\u00a7][0-9a-fk-or#]|\\{[a-z_]+\\}");

    /** True when a language value is in the pre-MiniMessage format. */
    public static boolean legacy(String value) {
        return value != null && LEGACY.matcher(value).find();
    }

    private YamlConfiguration lang;
    private String prefix;

    public Messages(Plugin plugin, String language) {
        reload(plugin, language);
    }

    /** Reloads the language file in place so held references stay valid after a config reload. */
    public void reload(Plugin plugin, String language) {
        this.lang = loadLanguage(plugin, language);
        this.prefix = java.util.Objects.requireNonNullElse(lang.getString("prefix"), "");
    }

    private YamlConfiguration loadLanguage(Plugin plugin, String language) {
        String resource = "lang/" + language + ".yml";
        File file = new File(plugin.getDataFolder(), resource);
        if (!file.exists()) {
            // Copy the bundled default if present, otherwise fall back to en.
            if (plugin.getResource(resource) != null) {
                plugin.saveResource(resource, false);
            } else {
                plugin.getLogger().warning("Language '" + language + "' not found, falling back to en.");
                resource = "lang/en.yml";
                file = new File(plugin.getDataFolder(), resource);
                if (!file.exists() && plugin.getResource(resource) != null) {
                    plugin.saveResource(resource, false);
                }
            }
        }

        YamlConfiguration config = file.exists()
                ? YamlConfiguration.loadConfiguration(file)
                : new YamlConfiguration();

        // Layer bundled defaults so new keys never break an old file.
        InputStream defaults = plugin.getResource(resource);
        if (defaults != null) {
            YamlConfiguration bundled = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(defaults, StandardCharsets.UTF_8));
            config.setDefaults(bundled);
            java.util.List<String> replaced = new java.util.ArrayList<>();
            for (String key : bundled.getKeys(true)) {
                if (config.isSet(key) && config.isString(key) && legacy(config.getString(key))
                        && !legacy(bundled.getString(key))) {
                    replaced.add(key);
                }
            }
            if (!replaced.isEmpty() && file.exists()) {
                File backup = new File(file.getParentFile(), file.getName() + ".old-format-" + System.currentTimeMillis());
                try {
                    java.nio.file.Files.copy(file.toPath(), backup.toPath());
                } catch (java.io.IOException e) {
                    plugin.getLogger().warning("Could not back up " + file + ": " + e.getMessage());
                }
                for (String key : replaced) {
                    config.set(key, bundled.getString(key));
                }
                plugin.getLogger().warning("Replaced " + replaced.size() + " old-format texts in " + file.getName()
                        + " with the bundled ones; the old file is " + backup.getName() + ".");
            }
            if (file.exists()) {
                config.options().copyDefaults(true);
                try {
                    config.save(file);
                } catch (java.io.IOException e) {
                    plugin.getLogger().warning("Could not update " + file + ": " + e.getMessage());
                }
            }
        }
        return config;
    }

    /**
     * The value of a key, falling back to the bundled text and then to the key itself. A plain
     * getString(key, key) would skip the bundled defaults and show new keys as their names until
     * the next restart.
     */
    private String text(String key) {
        String value = lang.getString(key);
        return value != null ? value : key;
    }

    /** Plain text for a key with &lt;placeholder&gt; replacements and no prefix, for Telegram. */
    public String raw(String key, String... replacements) {
        String value = text(key);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            value = value.replace("<" + replacements[i] + ">", replacements[i + 1]);
        }
        return value;
    }

    /** Prefixed component ready to send to a player or console. */
    public Component get(String key, String... replacements) {
        return MM.deserialize(prefix + text(key), resolvers(replacements));
    }

    /** A ready component, such as an answer from another plugin, with our prefix. */
    public Component prefixed(Component text) {
        return MM.deserialize(prefix).append(text);
    }

    /** Component without the plugin prefix (for list lines etc.). */
    public Component line(String key, String... replacements) {
        return MM.deserialize(text(key), resolvers(replacements));
    }

    private static TagResolver resolvers(String... pairs) {
        TagResolver.Builder builder = TagResolver.builder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            builder.resolver(PARSED.contains(pairs[i])
                    ? Placeholder.parsed(pairs[i], pairs[i + 1])
                    : Placeholder.unparsed(pairs[i], pairs[i + 1]));
        }
        return builder.build();
    }
}
