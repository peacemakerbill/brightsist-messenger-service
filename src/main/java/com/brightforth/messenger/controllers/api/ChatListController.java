package com.brightforth.messenger.controllers.api;

import com.brightforth.messenger.exceptions.HttpStatusException;
import com.brightforth.messenger.models.Chat;
import java.security.Principal;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Pinned and archived chats, which are each person's own, and how many may be pinned, which an administrator sets. */
@RestController
public class ChatListController {

    private static final String FLAGS = "hub_chat_flags";
    private static final String SETTINGS = "hub_chat_list_settings";
    private static final int DEFAULT_PINS = 5;
    private static final int MOST_PINS = 50;

    public record Limit(int maxPins) {}

    private final MongoTemplate mongo;

    public ChatListController(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @GetMapping("/api/v1/chat-list")
    public Map<String, Object> get(Principal me) {
        List<String> pins = pins(me);
        List<String> archived = mongo.find(mine(me).addCriteria(Criteria.where("archived").is(true)), Document.class, FLAGS)
                .stream().map(d -> d.getString("chatId")).toList();
        return Map.of("maxPins", maxPins(), "pins", pins, "archived", archived);
    }

    @PutMapping("/api/v1/chat-list/{chatId}/pin")
    public synchronized Map<String, Object> pin(Principal me, @PathVariable String chatId) {
        member(me, chatId);
        List<String> pins = pins(me);
        int most = maxPins();
        if (!pins.contains(chatId) && pins.size() >= most) {
            throw HttpStatusException.badRequest(most == 0 ? "Pinning chats is turned off"
                    : "You can pin up to " + most + (most == 1 ? " chat" : " chats") + ". Unpin one first");
        }
        mongo.upsert(one(me, chatId), new Update().set("pinnedAt", new Date()).set("archived", false), FLAGS);
        return get(me);
    }

    @DeleteMapping("/api/v1/chat-list/{chatId}/pin")
    public Map<String, Object> unpin(Principal me, @PathVariable String chatId) {
        mongo.updateFirst(one(me, chatId), new Update().unset("pinnedAt"), FLAGS);
        return get(me);
    }

    /** An archived chat leaves the main list and is no longer pinned. */
    @PutMapping("/api/v1/chat-list/{chatId}/archive")
    public Map<String, Object> archive(Principal me, @PathVariable String chatId) {
        member(me, chatId);
        mongo.upsert(one(me, chatId), new Update().set("archived", true).unset("pinnedAt"), FLAGS);
        return get(me);
    }

    @DeleteMapping("/api/v1/chat-list/{chatId}/archive")
    public Map<String, Object> unarchive(Principal me, @PathVariable String chatId) {
        mongo.updateFirst(one(me, chatId), new Update().set("archived", false), FLAGS);
        return get(me);
    }

    @GetMapping("/api/v1/admin/chat-list")
    public Limit limit() {
        return new Limit(maxPins());
    }

    /** Lowering the number leaves existing pins alone; people just cannot add more until they are under it. */
    @PutMapping("/api/v1/admin/chat-list")
    public Limit setLimit(@RequestBody Limit wanted) {
        if (wanted.maxPins() < 0 || wanted.maxPins() > MOST_PINS) {
            throw HttpStatusException.badRequest("Choose a number from 0 to " + MOST_PINS);
        }
        mongo.upsert(Query.query(Criteria.where("_id").is("chats")), new Update().set("maxPins", wanted.maxPins()), SETTINGS);
        return new Limit(wanted.maxPins());
    }

    /** Newest first. A chat they have since deleted or left does not take up one of their places. */
    private List<String> pins(Principal me) {
        List<String> ids = mongo.find(mine(me).addCriteria(Criteria.where("pinnedAt").ne(null))
                        .with(Sort.by(Sort.Direction.DESC, "pinnedAt")), Document.class, FLAGS)
                .stream().map(d -> d.getString("chatId")).toList();
        if (ids.isEmpty()) return ids;
        List<String> live = mongo.find(Query.query(Criteria.where("id").in(ids).and("participantIds").is(me.getName())
                        .and("hiddenBy").ne(me.getName())), Chat.class)
                .stream().map(Chat::getId).toList();
        return ids.stream().filter(live::contains).toList();
    }

    private int maxPins() {
        Document d = mongo.findById("chats", Document.class, SETTINGS);
        return d == null ? DEFAULT_PINS : d.getInteger("maxPins", DEFAULT_PINS);
    }

    private void member(Principal me, String chatId) {
        Chat chat = mongo.findById(chatId, Chat.class);
        if (chat == null || !chat.getParticipantIds().contains(me.getName())) {
            throw HttpStatusException.forbidden("You are not in this chat");
        }
    }

    private static Query mine(Principal me) {
        return Query.query(Criteria.where("userId").is(me.getName()));
    }

    private static Query one(Principal me, String chatId) {
        return Query.query(Criteria.where("userId").is(me.getName()).and("chatId").is(chatId));
    }
}
