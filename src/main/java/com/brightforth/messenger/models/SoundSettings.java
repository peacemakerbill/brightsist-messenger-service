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
    private String waitingTone = "pulse";
    private boolean popups = true;
    private boolean popupText = true;
    private boolean quiet = false;
    private boolean ringWhenQuiet = true;
    private boolean enterSends = true;
    private boolean clock24 = true;
    private boolean bigEmoji = true;
    private boolean swipeReply = true;
    private boolean confirmCall = false;
    private boolean startMuted = false;
    private boolean cameraOff = false;
    /** Minutes after midnight. */
    private int quietFrom = 1320;
    private int quietTo = 420;
    private int textSize = 1;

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
