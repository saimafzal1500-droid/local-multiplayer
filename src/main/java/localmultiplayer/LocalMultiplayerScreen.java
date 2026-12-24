package localmultiplayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import localmultiplayer.core.SessionId;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.storage.LevelStorageException;
import net.minecraft.world.level.storage.LevelSummary;
import org.jspecify.annotations.Nullable;

public final class LocalMultiplayerScreen extends Screen {
    private enum Tab { HOST_WORLD, SESSION_ID, JOIN_WORLDS, INVITE_FRIENDS }

    private static final int ROW = 24;
    private static final int TAB_TOP = 28;
    private static final int CONTENT_TOP = 62;
    private static final int COPIED_TICKS = 40;

    private static Tab lastTab = Tab.HOST_WORLD;

    private final @Nullable Screen parent;
    private Tab tab = lastTab;
    private String typedId = "";
    private boolean showIdError;
    private boolean hostFailed;
    private @Nullable CompletableFuture<List<LevelSummary>> worlds;
    private int page;
    private int copiedTicks;
    private String shownState = "";
    private int y;

    public LocalMultiplayerScreen(@Nullable Screen parent) {
        super(Component.translatable("localmultiplayer.title"));
        this.parent = parent;
    }

    /** Shown right after a world starts being hosted. */
    static LocalMultiplayerScreen sessionId() {
        lastTab = Tab.SESSION_ID;
        return new LocalMultiplayerScreen(null);
    }

    @Override
    protected void init() {
        shownState = state();
        line(title, 10);

        int tabWidth = Math.min(104, (width - 20) / Tab.values().length);
        int x = width / 2 - (tabWidth * Tab.values().length + 4 * (Tab.values().length - 1)) / 2;
        for (Tab t : Tab.values()) {
            Component name = t == tab ? tabName(t).withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE) : tabName(t);
            addRenderableWidget(Button.builder(name, b -> open(t)).bounds(x, TAB_TOP, tabWidth, 20).build());
            x += tabWidth + 4;
        }

        y = CONTENT_TOP;
        switch (tab) {
            case HOST_WORLD -> initHostWorld();
            case SESSION_ID -> initSessionId();
            case JOIN_WORLDS -> initJoinWorlds();
            case INVITE_FRIENDS -> initInviteFriends();
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose())
                .bounds(width / 2 - 100, height - 26, 200, 20).build());
    }

    private void initSessionId() {
        HostSession session = HostSession.current();
        if (session == null) {
            text(Component.translatable(inFriendsWorld() ? "localmultiplayer.guest" : "localmultiplayer.id.not_hosting"));
            if (!inFriendsWorld()) {
                button(Component.translatable("localmultiplayer.tab.host_world"), b -> open(Tab.HOST_WORLD));
            }
            return;
        }
        String id = session.sessionId();
        if (id == null) {
            text(Component.translatable("localmultiplayer.id.connecting"));
            return;
        }
        line(Component.literal(id).withStyle(ChatFormatting.GREEN), y);
        y += 16;
        addRenderableWidget(Button.builder(
                        Component.translatable(copiedTicks > 0 ? "localmultiplayer.copied" : "localmultiplayer.id.copy"),
                        b -> copy(id))
                .bounds(width / 2 - 102, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("localmultiplayer.id.new"), b -> session.gate.renew())
                .bounds(width / 2 + 2, y, 100, 20).build());
        y += 28;
        text(Component.translatable("localmultiplayer.id.help"));
        if (session.link() == HostSession.Link.OFFLINE) {
            text(Component.translatable("localmultiplayer.id.offline").withStyle(ChatFormatting.YELLOW));
        }
        int waiting = session.gate.pending().size();
        if (waiting > 0) {
            button(Component.translatable("localmultiplayer.id.requests", waiting), b -> open(Tab.JOIN_WORLDS));
        }
    }

    private void initHostWorld() {
        HostSession session = HostSession.current();
        if (session != null) {
            text(Component.translatable("localmultiplayer.host.hosting", session.worldName()).withStyle(ChatFormatting.GREEN));
            text(Component.translatable("localmultiplayer.host.friends", Math.max(0, onlineNames().size() - 1)));
            button(Component.translatable("localmultiplayer.host.get_id"), b -> open(Tab.SESSION_ID));
            button(Component.translatable("localmultiplayer.host.stop"), b -> {
                HostSession.stopHosting();
                rebuildWidgets();
            });
            text(Component.translatable("localmultiplayer.host.stop_help").withStyle(ChatFormatting.GRAY));
        } else if (inFriendsWorld()) {
            text(Component.translatable("localmultiplayer.guest"));
        } else if (minecraft.hasSingleplayerServer()) {
            if (hostFailed || minecraft.getSingleplayerServer().isPublished()) {
                text(Component.translatable("localmultiplayer.host.already_lan").withStyle(ChatFormatting.YELLOW));
                return;
            }
            text(Component.translatable("localmultiplayer.host.this_help"));
            button(Component.translatable("localmultiplayer.host.this"), b -> {
                hostFailed = !HostSession.start(minecraft);
                if (hostFailed) {
                    rebuildWidgets();
                } else {
                    open(Tab.SESSION_ID);
                }
            });
        } else {
            initWorldList();
        }
    }

    private void initWorldList() {
        if (worlds == null) {
            worlds = loadWorlds();
        }
        if (!worlds.isDone()) {
            text(Component.translatable("localmultiplayer.host.loading"));
            return;
        }
        List<LevelSummary> list = worlds.join();
        text(Component.translatable(list.isEmpty() ? "localmultiplayer.host.no_worlds" : "localmultiplayer.host.pick"));
        button(Component.translatable("localmultiplayer.host.create"), b -> {
            CreateWorldScreen.openFresh(minecraft, () -> minecraft.setScreen(this));
            LocalMultiplayer.hostNextWorld();
        });
        int perPage = rowsLeft();
        int from = firstOnPage(list.size(), perPage);
        for (LevelSummary world : list.subList(from, Math.min(list.size(), from + perPage))) {
            String name = font.plainSubstrByWidth(world.getLevelName(), 210);
            row(Component.literal(name), null, null, Component.translatable("localmultiplayer.host.start"), () -> {
                LocalMultiplayer.hostNextWorld();
                minecraft.createWorldOpenFlows().openWorld(world.getLevelId(), () -> minecraft.setScreen(this));
            });
        }
    }

    /** Newest first, without worlds this version of the game cannot open. */
    private CompletableFuture<List<LevelSummary>> loadWorlds() {
        try {
            return minecraft.getLevelSource().loadLevelSummaries(minecraft.getLevelSource().findLevelCandidates())
                    .thenApply(all -> all.stream().filter(LevelSummary::primaryActionActive).sorted().toList())
                    .exceptionally(e -> {
                        LocalMultiplayer.LOGGER.warn("Could not read the world list", e);
                        return List.of();
                    });
        } catch (LevelStorageException e) {
            LocalMultiplayer.LOGGER.warn("Could not read the world list", e);
            return CompletableFuture.completedFuture(List.of());
        }
    }

    private void initJoinWorlds() {
        HostSession session = HostSession.current();
        if (session != null) {
            List<String> names = session.gate.pending();
            text(Component.translatable(names.isEmpty()
                    ? "localmultiplayer.request.none" : "localmultiplayer.request.list"));
            for (String name : names.subList(0, Math.min(names.size(), rowsLeft()))) {
                row(Component.literal(name),
                        Component.translatable("localmultiplayer.accept"), () -> LocalMultiplayer.answer(name, true),
                        Component.translatable("localmultiplayer.deny"), () -> LocalMultiplayer.answer(name, false));
            }
            return;
        }
        if (minecraft.level != null) {
            text(Component.translatable(minecraft.hasSingleplayerServer()
                    ? "localmultiplayer.join.in_world" : "localmultiplayer.guest"));
            return;
        }
        text(Component.translatable("localmultiplayer.join.help"));
        EditBox box = new EditBox(font, width / 2 - 150, y, 240, 20, Component.translatable("localmultiplayer.tab.session_id"));
        box.setMaxLength(1000);
        box.setHint(Component.translatable("localmultiplayer.join.hint").withStyle(ChatFormatting.DARK_GRAY));
        box.setValue(typedId);
        box.setResponder(value -> typedId = value);
        addRenderableWidget(box);
        addRenderableWidget(Button.builder(Component.translatable("localmultiplayer.join.paste"), b -> {
            typedId = SessionId.decode(minecraft.keyboardHandler.getClipboard())
                    .map(SessionId::encode).orElse(minecraft.keyboardHandler.getClipboard());
            showIdError = false;
            rebuildWidgets();
        }).bounds(width / 2 + 94, y, 56, 20).build());
        y += ROW;
        button(Component.translatable("localmultiplayer.join.send"), b -> {
            Optional<SessionId> id = SessionId.decode(typedId);
            if (id.isPresent()) {
                typedId = "";
                showIdError = false;
                Guest.join(minecraft, this, id.get());
            } else {
                showIdError = true;
                rebuildWidgets();
            }
        });
        if (showIdError) {
            text(Component.translatable("localmultiplayer.join.bad_id").withStyle(ChatFormatting.RED));
        }
        SavedData.LastWorld last = SavedData.lastWorld();
        if (last != null) {
            y += 6;
            button(Component.translatable("localmultiplayer.join.rejoin"), b -> Guest.rejoin(minecraft, this, last));
        }
    }

    private void initInviteFriends() {
        HostSession session = HostSession.current();
        String id = session == null ? null : session.sessionId();
        if (id == null) {
            text(Component.translatable("localmultiplayer.invite.not_sharing"));
        } else {
            text(Component.translatable("localmultiplayer.invite.help"));
            button(Component.translatable(copiedTicks > 0 ? "localmultiplayer.copied" : "localmultiplayer.invite.copy"),
                    b -> copy(Component.translatable("localmultiplayer.invite.message", id).getString()));
        }

        List<String> friends = SavedData.friends();
        text(Component.translatable(friends.isEmpty()
                ? "localmultiplayer.invite.no_friends" : "localmultiplayer.invite.friends").withStyle(ChatFormatting.GRAY));
        int perPage = rowsLeft();
        int from = firstOnPage(friends.size(), perPage);
        List<String> online = onlineNames();
        for (String name : friends.subList(from, Math.min(friends.size(), from + perPage))) {
            boolean here = session != null && online.contains(name);
            Component label = Component.literal(name).append(here
                    ? Component.translatable("localmultiplayer.invite.online").withStyle(ChatFormatting.GREEN)
                    : Component.empty());
            row(label, null, null,
                    Component.translatable(here ? "localmultiplayer.invite.kick" : "localmultiplayer.invite.remove"),
                    () -> {
                        if (here) {
                            session.kick(name);
                        } else {
                            SavedData.removeFriend(name);
                        }
                    });
        }
    }

    @Override
    public void tick() {
        if (copiedTicks > 0) {
            copiedTicks--;
        }
        if (!shownState.equals(state())) {
            rebuildWidgets();
        }
    }

    /** Everything on this screen that can change by itself. */
    private String state() {
        HostSession session = HostSession.current();
        List<Object> parts = new ArrayList<>(List.of(copiedTicks > 0, SavedData.friends(), onlineNames(),
                worlds != null && worlds.isDone()));
        if (session != null) {
            parts.add(session.link());
            parts.add(String.valueOf(session.sessionId()));
            parts.add(session.gate.pending());
        }
        return parts.toString();
    }

    private List<String> onlineNames() {
        return minecraft.getConnection() == null ? List.of()
                : minecraft.getConnection().getOnlinePlayers().stream().map(p -> p.getProfile().name()).sorted().toList();
    }

    private void open(Tab next) {
        tab = next;
        page = 0;
        lastTab = next;
        copiedTicks = 0;
        showIdError = false;
        rebuildWidgets();
    }

    private void copy(String text) {
        minecraft.keyboardHandler.setClipboard(text);
        copiedTicks = COPIED_TICKS;
    }

    private void line(Component text, int top) {
        int textWidth = font.width(text);
        addRenderableWidget(new StringWidget((width - textWidth) / 2, top, textWidth, 9, text, font));
    }

    private void text(Component text) {
        MultiLineTextWidget widget = new MultiLineTextWidget(text, font)
                .setMaxWidth(Math.min(300, width - 20)).setCentered(true);
        widget.setPosition(width / 2 - widget.getWidth() / 2, y);
        addRenderableWidget(widget);
        y += widget.getHeight() + 6;
    }

    private void button(Component label, Button.OnPress action) {
        addRenderableWidget(Button.builder(label, action).bounds(width / 2 - 100, y, 200, 20).build());
        y += ROW;
    }

    private void row(Component name, @Nullable Component first, @Nullable Runnable firstAction,
            Component second, Runnable secondAction) {
        addRenderableWidget(new StringWidget(width / 2 - 140, y + 6, font.width(name), 9, name, font));
        if (first != null && firstAction != null) {
            addRenderableWidget(Button.builder(first, b -> firstAction.run()).bounds(width / 2 + 16, y, 60, 20).build());
        }
        addRenderableWidget(Button.builder(second, b -> secondAction.run()).bounds(width / 2 + 80, y, 60, 20).build());
        y += ROW;
    }

    /** Adds a next-page button when the list is too long, and returns where this page starts. */
    private int firstOnPage(int size, int perPage) {
        int pages = Math.max(1, (size + perPage - 1) / perPage);
        page %= pages;
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal((page + 1) + "/" + pages + " >"), b -> {
                page++;
                rebuildWidgets();
            }).bounds(width / 2 + 104, height - 26, 46, 20).build());
        }
        return page * perPage;
    }

    private boolean inFriendsWorld() {
        return minecraft.level != null && !minecraft.hasSingleplayerServer();
    }

    private int rowsLeft() {
        return Math.max(1, (height - 32 - y) / ROW);
    }

    private static MutableComponent tabName(Tab tab) {
        return Component.translatable(switch (tab) {
            case HOST_WORLD -> "localmultiplayer.tab.host_world";
            case SESSION_ID -> "localmultiplayer.tab.session_id";
            case JOIN_WORLDS -> "localmultiplayer.tab.join_worlds";
            case INVITE_FRIENDS -> "localmultiplayer.tab.invite_friends";
        });
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
