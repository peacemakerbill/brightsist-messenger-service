package com.brightforth.messenger.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** One person's sounds and chat look. The id is the person's id. */
@Data
@Document(collection = "hub_sound_settings")
public class SoundSettings {

    @Id
    private String userId;

    private String ringtone = "classic";
    private String messageTone = "pop";
    private String groupTone = "drop";
    private String sentTone = "tick";
    private boolean playInApp = true;
    private boolean playSent = true;
    private int volume = 80;
    private String chatStyle = "fresh";
    private boolean wallpaper = true;

    /** A different message sound for one chat: chat id to tone id. */
    private Map<String, String> chatTones = new LinkedHashMap<>();

    /** Sounds this person uploaded. */
    private List<CustomTone> tones = new ArrayList<>();

    @Data
    public static class CustomTone {
        private String id;
        private String name;
        private String mimeType;
        private long size;
        private String storagePath;
    }
}
