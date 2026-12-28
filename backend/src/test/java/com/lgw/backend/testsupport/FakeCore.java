package com.lgw.backend.testsupport;

import com.lgw.backend.core.CoreCommandSender;
import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Fake core for service tests, without network: records the commands and answers each one with the events
 * {@link #script} returns. The answers are delivered to the listeners on a separate single thread, like the
 * reader thread of the real connection: after the command was sent, in order.
 */
public final class FakeCore implements CoreCommandSender, AutoCloseable {

    /** A small map set, as the core describes it. */
    public static final CoreEvent.MapDetails HAMLET = new CoreEvent.MapDetails("hamlet", "A few houses around a well",
            List.of(new CoreEvent.MapDetails.Node("well", 4), new CoreEvent.MapDetails.Node("barn", 2),
                    new CoreEvent.MapDetails.Node("orchard", 2), new CoreEvent.MapDetails.Node("chapel", 2)),
            List.of(List.of("well", "barn"), List.of("well", "orchard"), List.of("well", "chapel"),
                    List.of("barn", "orchard")),
            Map.of(2, List.of("barn", "chapel"), 3, List.of("barn", "orchard", "chapel")));

    /** Another map set, for two players only. */
    public static final CoreEvent.MapDetails DUO = new CoreEvent.MapDetails("duo", "Two places",
            List.of(new CoreEvent.MapDetails.Node("a", 2), new CoreEvent.MapDetails.Node("b", 2)),
            List.of(List.of("a", "b")),
            Map.of(2, List.of("a", "b")));

    /** The standard roles of the core: a villager without ability, a werewolf with an unlimited MARK. */
    public static final CoreEvent.RoleList ROLES = new CoreEvent.RoleList(List.of(
            new CoreEvent.RoleList.RoleSummary("villager", "VILLAGER", List.of()),
            new CoreEvent.RoleList.RoleSummary("werewolf", "WEREWOLF", List.of(new CoreEvent.RoleList.AbilitySummary(
                    "MARK", "mark a player on the same place, at night", "unlimited"))),
            new CoreEvent.RoleList.RoleSummary("cupid", "SOLO", List.of(new CoreEvent.RoleList.AbilitySummary(
                    "PAIR", "make two players fall in love, the first night", "1 per game"))),
            new CoreEvent.RoleList.RoleSummary("assassin", "SOLO", List.of(new CoreEvent.RoleList.AbilitySummary(
                    "ASSASSINATE", "kill a player on the same place, at night", "1 per phase, not two days in a row")))));

    /** Every command received, in order. */
    public final List<CoreCommand> commands = Collections.synchronizedList(new ArrayList<>());

    /** The roles the core knows, for {@link #answerMapQuery}. */
    public volatile CoreEvent.RoleList roles = ROLES;

    /** How the core answers; by default, map queries only ({@link #answerMapQuery}). */
    public volatile Function<CoreCommand, List<CoreEvent>> script = this::answerMapQuery;

    /** Map sets the core knows, for {@link #answerMapQuery}. */
    public volatile List<CoreEvent.MapDetails> catalog = List.of(DUO, HAMLET);

    private final ExecutorService readerThread = Executors.newSingleThreadExecutor();
    private volatile List<CoreEventListener> listeners = List.of();

    public void listen(List<CoreEventListener> listeners) {
        this.listeners = List.copyOf(listeners);
    }

    @Override
    public void send(CoreCommand command) {
        commands.add(command);
        List<CoreEvent> answer = script.apply(command);
        readerThread.execute(() -> deliver(answer));
    }

    /** Pushes events as if the core sent them on its own, and waits until the listeners handled them. */
    public void push(CoreEvent... events) throws Exception {
        readerThread.submit(() -> deliver(List.of(events))).get(1, TimeUnit.SECONDS);
    }

    /** Tells the listeners the connection is open, as the real client does on each connection. */
    public void connect() throws Exception {
        readerThread.submit(() -> listeners.forEach(CoreEventListener::onCoreConnected)).get(1, TimeUnit.SECONDS);
    }

    /** Commands of a given type received so far. */
    public <T extends CoreCommand> List<T> commandsOf(Class<T> type) {
        synchronized (commands) {
            return commands.stream().filter(type::isInstance).map(type::cast).toList();
        }
    }

    private void deliver(List<CoreEvent> events) {
        for (CoreEvent event : events) {
            listeners.forEach(listener -> listener.onEvent(event));
        }
    }

    /**
     * Answers {@code LIST_MAPS} and {@code GET_MAP} like the core, from {@link #catalog}, and {@code LIST_ROLES}
     * with {@link #roles}; nothing else.
     */
    public List<CoreEvent> answerMapQuery(CoreCommand command) {
        return switch (command) {
            case CoreCommand.ListMaps _ -> List.of(new CoreEvent.MapList(catalog.stream()
                    .sorted(java.util.Comparator.comparing(CoreEvent.MapDetails::name))
                    .map(map -> new CoreEvent.MapList.MapSummary(map.name(), map.description(),
                            map.spawns().keySet().stream().sorted().toList()))
                    .toList()));
            case CoreCommand.GetMap get -> List.of(catalog.stream()
                    .filter(map -> map.name().equals(get.map()))
                    .<CoreEvent>map(map -> map)
                    .findFirst()
                    .orElse(new CoreEvent.MapNotFound(get.map(), "unknown map: " + get.map())));
            case CoreCommand.ListRoles _ -> List.of(roles);
            default -> List.of();
        };
    }

    @Override
    public void close() {
        readerThread.shutdownNow();
    }
}
