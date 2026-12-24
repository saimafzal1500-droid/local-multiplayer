package localmultiplayer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/** Friends who have joined before, and the last world this player joined. */
public final class SavedData {
    public record LastWorld(String address, String key) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("localmultiplayer.json");
    private static SavedData instance = load();

    private List<String> friends = new ArrayList<>();
    private @Nullable LastWorld lastWorld;

    private SavedData() {}

    public static synchronized List<String> friends() {
        return List.copyOf(instance.friends);
    }

    public static synchronized void addFriend(String name) {
        if (!instance.friends.contains(name)) {
            instance.friends.add(name);
            save();
        }
    }

    public static synchronized void removeFriend(String name) {
        instance.friends.remove(name);
        save();
    }

    public static synchronized @Nullable LastWorld lastWorld() {
        return instance.lastWorld;
    }

    public static synchronized void setLastWorld(LastWorld world) {
        instance.lastWorld = world;
        save();
    }

    private static SavedData load() {
        if (Files.exists(FILE)) {
            try {
                SavedData data = GSON.fromJson(Files.readString(FILE), SavedData.class);
                if (data != null && data.friends != null) {
                    return data;
                }
            } catch (IOException | JsonParseException e) {
                LocalMultiplayer.LOGGER.warn("Could not read {}, starting with an empty list", FILE, e);
            }
        }
        return new SavedData();
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(instance));
        } catch (IOException e) {
            LocalMultiplayer.LOGGER.warn("Could not save {}", FILE, e);
        }
    }
}
