package com.lgw.backend.voice;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.events.channel.ChannelDeleteEvent;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.session.SessionRecreateEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.InvalidTokenException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The voice channels of the Discord server, through a bot. The bot never joins a channel. The server has other uses:
 * only the channels this application made, in the configured category, are ever deleted.
 */
class JdaVoiceServer extends ListenerAdapter implements VoiceServer {

    private static final Logger log = LoggerFactory.getLogger(JdaVoiceServer.class);

    static final String LOBBY_PREFIX = "🐺 Salon de ";
    /** The names given to the rooms (see {@link #isOwnRoom}). */
    private static final Pattern OWN_ROOM = Pattern.compile(Pattern.quote(LOBBY_PREFIX) + ".*"
            + "|[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final int MAX_NAME_LENGTH = 100;

    private static final EnumSet<Permission> NEEDED = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MANAGE_CHANNEL,
            Permission.VOICE_CONNECT, Permission.VOICE_MOVE_OTHERS);
    private static final EnumSet<Permission> NONE = EnumSet.noneOf(Permission.class);
    private static final long TIMEOUT_SECONDS = 15;
    private static final long LOGIN_RETRY_SECONDS = 30;

    private final VoiceProperties properties;
    private volatile Listener listener;
    private volatile JDA jda;
    private volatile Thread login;
    private volatile boolean closed;

    JdaVoiceServer(VoiceProperties properties) {
        this.properties = properties;
    }

    @Override
    public void start(Listener listener) {
        this.listener = listener;
        login = Thread.ofVirtual().name("voice-login").start(this::login);
    }

    /** Discord may be down at the start: tries again until it answers, unless the token is wrong. */
    private void login() {
        while (!closed) {
            try {
                JDA connected = JDABuilder.createLight(properties.botToken(), GatewayIntent.GUILD_VOICE_STATES)
                        .enableCache(CacheFlag.VOICE_STATE)
                        .setMemberCachePolicy(MemberCachePolicy.VOICE)
                        // Closed by Spring, after the rooms.
                        .setEnableShutdownHook(false)
                        .addEventListeners(this)
                        .build();
                jda = connected;
                if (closed) {
                    connected.shutdownNow();
                }
                return;
            } catch (InvalidTokenException e) {
                log.error("Voice is off: Discord refused the token of the bot (DISCORD_BOT_TOKEN)");
                return;
            } catch (RuntimeException e) {
                log.warn("Voice: cannot connect to Discord, trying again in {} s: {}", LOGIN_RETRY_SECONDS,
                        e.toString());
            }
            try {
                TimeUnit.SECONDS.sleep(LOGIN_RETRY_SECONDS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    @Override
    public void onReady(ReadyEvent event) {
        jda = event.getJDA();
        connected();
    }

    @Override
    public void onSessionRecreate(SessionRecreateEvent event) {
        connected();
    }

    private void connected() {
        Guild guild = jda.getGuildById(properties.guildId());
        if (guild == null) {
            log.error("Voice is off: the bot is not in the Discord server {} (DISCORD_GUILD_ID): invite it, then "
                    + "restart the backend", properties.guildId());
            return;
        }
        Category category = guild.getCategoryById(properties.categoryId());
        if (category == null) {
            log.error("Voice is off: no category {} that the bot can see in the Discord server {} "
                    + "(DISCORD_VOICE_CATEGORY_ID): fix it, then restart the backend", properties.categoryId(),
                    guild.getName());
            return;
        }
        EnumSet<Permission> missing = EnumSet.copyOf(NEEDED);
        missing.removeAll(guild.getSelfMember().getPermissions(category));
        if (!missing.isEmpty()) {
            log.error("Voice: the bot lacks permissions on the category {}: {}", category.getName(), missing);
        }
        Map<String, String> locations = new HashMap<>();
        for (VoiceChannel channel : guild.getVoiceChannels()) {
            for (Member member : channel.getMembers()) {
                locations.put(member.getId(), channel.getId());
            }
        }
        Set<String> leftovers = new HashSet<>();
        for (VoiceChannel channel : category.getVoiceChannels()) {
            if (isOwnRoom(channel)) {
                leftovers.add(channel.getId());
            }
        }
        log.info("Voice: connected to the Discord server {}, category {}", guild.getName(), category.getName());
        listener.onReady(locations, leftovers);
    }

    /**
     * Whether this application made the channel, going by its place, its name and the permissions the bot gave itself
     * on it: a channel somebody else made is never taken for one of ours.
     */
    private boolean isOwnRoom(VoiceChannel channel) {
        return properties.categoryId().equals(channel.getParentCategoryId())
                && !channel.getName().equals(properties.hub())
                && OWN_ROOM.matcher(channel.getName()).matches()
                && channel.getPermissionOverride(channel.getGuild().getSelfMember()) != null;
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        if (event.getGuild().getId().equals(properties.guildId())) {
            listener.onMoved(event.getMember().getId(),
                    event.getChannelJoined() == null ? null : event.getChannelJoined().getId());
        }
    }

    @Override
    public void onChannelDelete(ChannelDeleteEvent event) {
        if (event.isFromGuild() && event.getGuild().getId().equals(properties.guildId())) {
            listener.onRoomDeleted(event.getChannel().getId());
        }
    }

    @Override
    public String hub() {
        Category category = category();
        return category.getVoiceChannels().stream()
                .filter(channel -> channel.getName().equals(properties.hub()))
                .findFirst()
                .orElseGet(() -> await(category.createVoiceChannel(properties.hub())))
                .getId();
    }

    @Override
    public String createLobbyRoom(String hostName) {
        String name = LOBBY_PREFIX + hostName;
        // Cut between two characters, never inside an emoji.
        int end = name.length() <= MAX_NAME_LENGTH ? name.length()
                : Character.isHighSurrogate(name.charAt(MAX_NAME_LENGTH - 1)) ? MAX_NAME_LENGTH - 1 : MAX_NAME_LENGTH;
        return createRoom(name.substring(0, end), Permission.VOICE_CONNECT);
    }

    @Override
    public String createGroupRoom() {
        // Hidden: Discord shows a channel to whoever is in it, so the players see their own room only.
        return createRoom(UUID.randomUUID().toString(), Permission.VIEW_CHANNEL);
    }

    private String createRoom(String name, Permission denied) {
        Guild guild = guild();
        ChannelAction<VoiceChannel> creation = category().createVoiceChannel(name)
                .addMemberPermissionOverride(guild.getSelfMember().getIdLong(), NEEDED, NONE)
                .addRolePermissionOverride(guild.getPublicRole().getIdLong(), NONE, EnumSet.of(denied));
        return await(creation).getId();
    }

    @Override
    public CompletableFuture<Boolean> move(String user, String room) {
        VoiceChannel channel = guild().getVoiceChannelById(room);
        if (channel == null) {
            throw new IllegalStateException("the channel " + room + " does not exist");
        }
        RestAction<Void> move;
        try {
            move = guild().moveVoiceMember(UserSnowflake.fromId(user), channel);
        } catch (IllegalStateException notInVoice) {
            return CompletableFuture.completedFuture(false);
        }
        return move.submit().handle((done, error) -> {
            if (error == null) {
                return true;
            }
            if (isError(error, ErrorResponse.USER_NOT_CONNECTED)) {
                return false;
            }
            throw new CompletionException(error);
        });
    }

    @Override
    public void delete(String room) {
        VoiceChannel channel = guild().getVoiceChannelById(room);
        if (channel == null) {
            return;
        }
        if (!isOwnRoom(channel)) {
            log.warn("Voice: the channel {} was renamed or moved, it is left as it is", channel.getName());
            return;
        }
        try {
            await(channel.delete());
        } catch (ErrorResponseException e) {
            if (!isError(e, ErrorResponse.UNKNOWN_CHANNEL)) {
                throw e;
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        if (login != null) {
            login.interrupt();
        }
        if (jda != null) {
            jda.shutdownNow();
        }
    }

    private Guild guild() {
        Guild guild = jda.getGuildById(properties.guildId());
        if (guild == null) {
            throw new IllegalStateException("the Discord server " + properties.guildId() + " is not available");
        }
        return guild;
    }

    private Category category() {
        Category category = guild().getCategoryById(properties.categoryId());
        if (category == null) {
            throw new IllegalStateException("the category " + properties.categoryId() + " does not exist any more");
        }
        return category;
    }

    private static boolean isError(Throwable error, ErrorResponse response) {
        return error instanceof ErrorResponseException e && e.getErrorResponse() == response;
    }

    private static <T> T await(RestAction<T> action) {
        CompletableFuture<T> result = action.submit();
        try {
            return result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : new IllegalStateException(e.getCause());
        } catch (TimeoutException e) {
            result.cancel(true);
            throw new IllegalStateException("Discord did not answer within " + TIMEOUT_SECONDS + " s", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }
}
