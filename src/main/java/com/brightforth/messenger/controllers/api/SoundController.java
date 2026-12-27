package com.brightforth.messenger.controllers.api;

import com.brightforth.messenger.exceptions.HttpStatusException;
import com.brightforth.messenger.models.SoundSettings;
import com.brightforth.messenger.models.StoredFile;
import com.brightforth.messenger.security.CurrentUserResolver;
import com.brightforth.messenger.services.storage.FileStorage;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Ringtones, notification sounds and chat look. Everyone sees and changes only their own. */
@RestController
@RequestMapping("/api/v1/sounds")
@RequiredArgsConstructor
public class SoundController {

    private static final long MAX_BYTES = 3L * 1024 * 1024;
    private static final int MAX_TONES = 10;
    private static final int MAX_CHAT_TONES = 500;
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    private final MongoTemplate mongo;
    private final FileStorage files;
    private final CurrentUserResolver currentUserResolver;

    @GetMapping
    public Map<String, Object> get(@RequestHeader("Authorization") String authHeader) {
        return view(load(me(authHeader)));
    }

    @PutMapping
    public Map<String, Object> save(@RequestBody SoundSettings wanted,
                                    @RequestHeader("Authorization") String authHeader) {
        SoundSettings s = load(me(authHeader));
        s.setRingtone(key(wanted.getRingtone(), s.getRingtone()));
        s.setMessageTone(key(wanted.getMessageTone(), s.getMessageTone()));
        s.setGroupTone(key(wanted.getGroupTone(), s.getGroupTone()));
        s.setSentTone(key(wanted.getSentTone(), s.getSentTone()));
        s.setChatStyle(key(wanted.getChatStyle(), s.getChatStyle()));
        s.setPlayInApp(wanted.isPlayInApp());
        s.setPlaySent(wanted.isPlaySent());
        s.setWallpaper(wanted.isWallpaper());
        s.setWaitingTone(key(wanted.getWaitingTone(), s.getWaitingTone()));
        s.setPopups(wanted.isPopups());
        s.setPopupText(wanted.isPopupText());
        s.setQuiet(wanted.isQuiet());
        s.setRingWhenQuiet(wanted.isRingWhenQuiet());
        s.setEnterSends(wanted.isEnterSends());
        s.setClock24(wanted.isClock24());
        s.setBigEmoji(wanted.isBigEmoji());
        s.setSwipeReply(wanted.isSwipeReply());
        s.setConfirmCall(wanted.isConfirmCall());
        s.setStartMuted(wanted.isStartMuted());
        s.setCameraOff(wanted.isCameraOff());
        s.setQuietFrom(Math.max(0, Math.min(1439, wanted.getQuietFrom())));
        s.setQuietTo(Math.max(0, Math.min(1439, wanted.getQuietTo())));
        s.setTextSize(Math.max(0, Math.min(2, wanted.getTextSize())));
        s.setVolume(Math.max(0, Math.min(100, wanted.getVolume())));
        Map<String, String> chats = new LinkedHashMap<>();
        if (wanted.getChatTones() != null) {
            wanted.getChatTones().forEach((chat, tone) -> {
                if (chats.size() < MAX_CHAT_TONES && tone != null
                        && KEY.matcher(chat).matches() && KEY.matcher(tone).matches()) {
                    chats.put(chat, tone);
                }
            });
        }
        s.setChatTones(chats);
        return view(mongo.save(s));
    }

    @PostMapping("/tones")
    public Map<String, Object> upload(@RequestParam MultipartFile file,
                                      @RequestHeader("Authorization") String authHeader) throws IOException {
        SoundSettings s = load(me(authHeader));
        if (file.isEmpty()) throw new IllegalArgumentException("Choose an audio file");
        if (file.getSize() > MAX_BYTES) throw HttpStatusException.tooLarge("Choose a sound of up to 3 MB");
        if (s.getTones().size() >= MAX_TONES) {
            throw new IllegalArgumentException("You can keep " + MAX_TONES + " sounds of your own. Delete one first");
        }
        byte[] head;
        try (InputStream in = file.getInputStream()) {
            head = in.readNBytes(12);
        }
        String type = audioType(head);
        if (type == null) throw new IllegalArgumentException("Choose an MP3, WAV, OGG, M4A, FLAC or WebM audio file");
        StoredFile saved;
        try (InputStream in = file.getInputStream()) {
            saved = files.storeTone(in, s.getUserId(), MAX_BYTES);
        }
        SoundSettings.CustomTone tone = new SoundSettings.CustomTone();
        tone.setId("own-" + UUID.randomUUID());
        tone.setName(name(file.getOriginalFilename()));
        tone.setMimeType(type);
        tone.setSize(saved.size());
        tone.setStoragePath(saved.relativePath());
        s.getTones().add(tone);
        try {
            return view(mongo.save(s));
        } catch (RuntimeException e) {
            files.deleteQuietly(saved.relativePath());
            throw e;
        }
    }

    @GetMapping("/tones/{id}")
    public ResponseEntity<Resource> sound(@PathVariable String id,
                                          @RequestHeader("Authorization") String authHeader) {
        SoundSettings.CustomTone tone = own(load(me(authHeader)), id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(tone.getMimeType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(files.open(tone.getStoragePath())));
    }

    @DeleteMapping("/tones/{id}")
    public Map<String, Object> delete(@PathVariable String id,
                                      @RequestHeader("Authorization") String authHeader) {
        SoundSettings s = load(me(authHeader));
        SoundSettings.CustomTone tone = own(s, id);
        s.getTones().remove(tone);
        // Anything that used this sound goes back to the standard one.
        if (id.equals(s.getRingtone())) s.setRingtone("classic");
        if (id.equals(s.getWaitingTone())) s.setWaitingTone("pulse");
        if (id.equals(s.getMessageTone())) s.setMessageTone("pop");
        if (id.equals(s.getGroupTone())) s.setGroupTone("drop");
        if (id.equals(s.getSentTone())) s.setSentTone("tick");
        s.getChatTones().values().removeIf(id::equals);
        SoundSettings saved = mongo.save(s);
        files.deleteQuietly(tone.getStoragePath());
        return view(saved);
    }

    private String me(String authHeader) {
        return currentUserResolver.resolve(authHeader).getId();
    }

    private SoundSettings load(String userId) {
        SoundSettings s = mongo.findById(userId, SoundSettings.class);
        if (s != null) return s;
        s = new SoundSettings();
        s.setUserId(userId);
        return s;
    }

    private static SoundSettings.CustomTone own(SoundSettings s, String id) {
        return s.getTones().stream().filter(t -> t.getId().equals(id)).findFirst()
                .orElseThrow(() -> HttpStatusException.notFound("TONE_MISSING", "That sound is no longer there"));
    }

    /** What the app is told. Where a file is kept stays on the server. */
    private static Map<String, Object> view(SoundSettings s) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ringtone", s.getRingtone());
        out.put("messageTone", s.getMessageTone());
        out.put("groupTone", s.getGroupTone());
        out.put("sentTone", s.getSentTone());
        out.put("playInApp", s.isPlayInApp());
        out.put("playSent", s.isPlaySent());
        out.put("volume", s.getVolume());
        out.put("chatStyle", s.getChatStyle());
        out.put("wallpaper", s.isWallpaper());
        out.put("waitingTone", s.getWaitingTone());
        out.put("popups", s.isPopups());
        out.put("popupText", s.isPopupText());
        out.put("quiet", s.isQuiet());
        out.put("ringWhenQuiet", s.isRingWhenQuiet());
        out.put("enterSends", s.isEnterSends());
        out.put("clock24", s.isClock24());
        out.put("bigEmoji", s.isBigEmoji());
        out.put("swipeReply", s.isSwipeReply());
        out.put("confirmCall", s.isConfirmCall());
        out.put("startMuted", s.isStartMuted());
        out.put("cameraOff", s.isCameraOff());
        out.put("quietFrom", s.getQuietFrom());
        out.put("quietTo", s.getQuietTo());
        out.put("textSize", s.getTextSize());
        out.put("chatTones", s.getChatTones());
        List<Map<String, Object>> tones = s.getTones().stream()
                .map(t -> Map.<String, Object>of("id", t.getId(), "name", t.getName(),
                        "mimeType", t.getMimeType(), "size", t.getSize()))
                .toList();
        out.put("tones", tones);
        return out;
    }

    private static String key(String value, String otherwise) {
        return value != null && KEY.matcher(value).matches() ? value : otherwise;
    }

    private static String name(String file) {
        String n = file == null ? "" : file.replaceAll("^.*[\\\\/]", "").replaceAll("\\.[^.]*$", "")
                .replaceAll("\\p{Cntrl}", "").trim();
        if (n.isEmpty()) return "My sound";
        return n.length() > 60 ? n.substring(0, 60) : n;
    }

    /** The kind of audio, read from the first bytes and not from the file's name. */
    static String audioType(byte[] h) {
        if (h.length < 12) return null;
        String start = new String(h, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (start.equals("RIFF") && new String(h, 8, 4, java.nio.charset.StandardCharsets.ISO_8859_1).equals("WAVE")) {
            return "audio/wav";
        }
        if (start.startsWith("ID3") || ((h[0] & 0xff) == 0xff && (h[1] & 0xe0) == 0xe0)) return "audio/mpeg";
        if (start.equals("OggS")) return "audio/ogg";
        if (start.equals("fLaC")) return "audio/flac";
        if (new String(h, 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1).equals("ftyp")) return "audio/mp4";
        if ((h[0] & 0xff) == 0x1a && (h[1] & 0xff) == 0x45 && (h[2] & 0xff) == 0xdf && (h[3] & 0xff) == 0xa3) {
            return "audio/webm";
        }
        return null;
    }
}
