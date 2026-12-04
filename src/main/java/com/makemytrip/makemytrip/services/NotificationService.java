package com.makemytrip.makemytrip.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.makemytrip.makemytrip.models.Notification;
import com.makemytrip.makemytrip.repositories.NotificationRepository;
import jakarta.annotation.PostConstruct;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Security;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

@Service
public class NotificationService {

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired(required = false)
    private com.makemytrip.makemytrip.repositories.PushSubscriptionRepository pushSubscriptionRepository;

    public static final String VAPID_PUBLIC_KEY = "BMOICxAqRpN8BuWnuDXbmAF6q4xJ2FQlIfhhTaP10ih4EUxKUzysZWB6EQVE0L6GFlWwzc4zl9TwI4aef05uwiQ";

    @Value("${webpush.vapid.public-key:" + VAPID_PUBLIC_KEY + "}")
    private String vapidPublicKey = VAPID_PUBLIC_KEY;

    @Value("${webpush.vapid.private-key:}")
    private String vapidPrivateKey = "";

    @Value("${webpush.vapid.subject:mailto:alerts@makemytrip.com}")
    private String vapidSubject = "mailto:alerts@makemytrip.com";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile PushService pushService;

    public String getVapidPublicKey() {
        return (vapidPublicKey != null && !vapidPublicKey.isBlank()) ? vapidPublicKey : VAPID_PUBLIC_KEY;
    }

    /**
     * Lazily initializes the BouncyCastle provider and Web Push PushService with VAPID keys.
     */
    protected PushService getPushService() {
        if (pushService != null) {
            return pushService;
        }
        String pub = getVapidPublicKey();
        if (pub == null || pub.isBlank() || vapidPrivateKey == null || vapidPrivateKey.isBlank()) {
            return null;
        }
        synchronized (this) {
            if (pushService == null) {
                try {
                    if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
                        Security.addProvider(new BouncyCastleProvider());
                    }
                    pushService = new PushService(pub, vapidPrivateKey, vapidSubject);
                } catch (Exception e) {
                    System.err.println("[WEB PUSH SERVICE] Failed to initialize PushService: " + e.getMessage());
                }
            }
        }
        return pushService;
    }

    public com.makemytrip.makemytrip.models.PushSubscription savePushSubscription(String userId, String endpoint, String p256dhKey, String authKey, String userAgent) {
        if (pushSubscriptionRepository == null || endpoint == null || endpoint.trim().isEmpty()) {
            return null;
        }
        String cleanEndpoint = endpoint.trim();
        com.makemytrip.makemytrip.models.PushSubscription sub = pushSubscriptionRepository.findByEndpoint(cleanEndpoint)
                .orElse(new com.makemytrip.makemytrip.models.PushSubscription());
        if (sub.getId() == null) {
            sub.setId("PUSH-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        }
        sub.setUserId(userId != null && !userId.trim().isEmpty() ? userId.trim() : "ALL");
        sub.setEndpoint(cleanEndpoint);
        sub.setP256dhKey(p256dhKey);
        sub.setAuthKey(authKey);
        sub.setUserAgent(userAgent);
        sub.setActive(true);
        sub.setCreatedAt(java.time.LocalDateTime.now());
        com.makemytrip.makemytrip.models.PushSubscription saved = pushSubscriptionRepository.save(sub);
        System.out.println("[WEB PUSH SERVICE] Registered browser push subscription for user: " + sub.getUserId() + " [endpoint: " + cleanEndpoint + "]");
        return saved;
    }

    public List<com.makemytrip.makemytrip.models.PushSubscription> getPushSubscriptions(String userId) {
        if (pushSubscriptionRepository == null) return Collections.emptyList();
        if (userId != null && !userId.trim().isEmpty() && !"ALL".equalsIgnoreCase(userId)) {
            return pushSubscriptionRepository.findByUserId(userId.trim());
        }
        return pushSubscriptionRepository.findByActiveTrue();
    }

    public void removePushSubscription(String endpoint) {
        if (pushSubscriptionRepository != null && endpoint != null) {
            pushSubscriptionRepository.deleteByEndpoint(endpoint.trim());
        }
    }

    public int dispatchWebPushToSubscribers(Notification notif) {
        if (pushSubscriptionRepository == null || notif == null) return 0;
        PushService service = getPushService();
        if (service == null) {
            System.err.println("[WEB PUSH SERVICE] Skipping Web Push dispatch: VAPID keys are not configured.");
            return 0;
        }

        String targetUser = notif.getUserId();
        List<com.makemytrip.makemytrip.models.PushSubscription> subscribers;
        if (targetUser == null || "ALL".equalsIgnoreCase(targetUser)) {
            subscribers = pushSubscriptionRepository.findByActiveTrue();
        } else {
            subscribers = pushSubscriptionRepository.findByUserId(targetUser).stream()
                    .filter(com.makemytrip.makemytrip.models.PushSubscription::isActive)
                    .collect(Collectors.toList());
        }

        byte[] payloadBytes;
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("title", notif.getTitle() != null ? notif.getTitle() : "MakeMyTour Alert");
            payload.put("body", notif.getDesc() != null ? notif.getDesc() : "New update received");
            payload.put("icon", "/favicon.ico");
            Map<String, Object> data = new HashMap<>();
            data.put("id", notif.getId());
            data.put("type", notif.getType());
            data.put("url", resolveTargetUrl(notif.getType()));
            payload.put("data", data);
            payloadBytes = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("[WEB PUSH SERVICE] Failed to serialize push payload: " + e.getMessage());
            return 0;
        }

        int sentCount = 0;
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        for (com.makemytrip.makemytrip.models.PushSubscription sub : subscribers) {
            if (sub.getEndpoint() == null || sub.getP256dhKey() == null || sub.getAuthKey() == null) {
                continue;
            }
            try {
                nl.martijndwars.webpush.Notification webPushNotif = new nl.martijndwars.webpush.Notification(
                        sub.getEndpoint(),
                        sub.getP256dhKey(),
                        sub.getAuthKey(),
                        payloadBytes
                );
                HttpResponse response = service.send(webPushNotif);
                int statusCode = response.getStatusLine().getStatusCode();
                if (statusCode >= 200 && statusCode < 300) {
                    sub.setLastNotifiedAt(now);
                    pushSubscriptionRepository.save(sub);
                    sentCount++;
                    System.out.println("[WEB PUSH SERVICE] Delivered Web Push -> HTTP " + statusCode + " (" + sub.getEndpoint() + ")");
                } else if (statusCode == 403 || statusCode == 404 || statusCode == 410) {
                    // Subscription expired, revoked, or bound to an old VAPID key; remove stale record.
                    pushSubscriptionRepository.deleteByEndpoint(sub.getEndpoint());
                    System.out.println("[WEB PUSH SERVICE] Removed stale/expired push subscription (" + statusCode + "): " + sub.getEndpoint());
                } else {
                    String errBody = "";
                    try {
                        if (response.getEntity() != null) {
                            errBody = new String(response.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8);
                        }
                    } catch (Exception ignored) {}
                    System.err.println("[WEB PUSH SERVICE] Push endpoint returned HTTP " + statusCode + " for " + sub.getEndpoint() + " body=" + errBody);
                }
            } catch (Exception e) {
                System.err.println("[WEB PUSH SERVICE] Delivery failure for " + sub.getEndpoint() + ": " + e.getMessage());
            }
        }
        return sentCount;
    }

    private String resolveTargetUrl(String type) {
        if ("flight".equalsIgnoreCase(type)) return "/flight-status";
        if ("refund".equalsIgnoreCase(type)) return "/profile";
        return "/";
    }

    private final Map<String, List<SseEmitter>> userEmitters = new ConcurrentHashMap<>();

    @PostConstruct
    public void cleanupLegacyBroadcastSpam() {
        try {
            if (notificationRepository == null) return;
            List<Notification> allNotifs = notificationRepository.findAll();
            List<Notification> toDelete = new ArrayList<>();
            for (Notification n : allNotifs) {
                if (n == null) continue;
                String uid = n.getUserId();
                String title = n.getTitle() != null ? n.getTitle() : "";
                String desc = n.getDesc() != null ? n.getDesc() : "";
                String type = n.getType() != null ? n.getType() : "";
                if ("ALL".equalsIgnoreCase(uid) || "all".equalsIgnoreCase(uid) || uid == null) {
                    if (title.contains("On Time") || title.contains("Boarding underway") || desc.contains("Check-in open")
                            || desc.contains("Taxiing to gate") || desc.contains("cruising altitude") || desc.contains("Boarding underway")) {
                        toDelete.add(n);
                    }
                }
            }
            if (!toDelete.isEmpty()) {
                notificationRepository.deleteAll(toDelete);
                System.out.println("[NOTIFICATIONS] Cleaned up " + toDelete.size() + " legacy broadcast flight notifications from database.");
            }
        } catch (Exception e) {
            System.err.println("[NOTIFICATIONS] Error during broadcast cleanup: " + e.getMessage());
        }
    }

    public void addEmitter(String userId, SseEmitter emitter) {
        String key = (userId != null && !userId.trim().isEmpty()) ? userId.trim() : "ALL";
        userEmitters.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> removeEmitter(key, emitter));
        emitter.onTimeout(() -> removeEmitter(key, emitter));
        emitter.onError((e) -> removeEmitter(key, emitter));
    }

    public void removeEmitter(String userId, SseEmitter emitter) {
        String key = (userId != null && !userId.trim().isEmpty()) ? userId.trim() : "ALL";
        List<SseEmitter> list = userEmitters.get(key);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                userEmitters.remove(key);
            }
        }
    }

    public void broadcastRealTimeNotification(Notification notif) {
        if (notif == null) return;

        List<SseEmitter> targets = new ArrayList<>();
        String targetUser = notif.getUserId();

        if (targetUser != null && userEmitters.containsKey(targetUser)) {
            targets.addAll(userEmitters.get(targetUser));
        }
        if (!"ALL".equalsIgnoreCase(targetUser) && userEmitters.containsKey("ALL")) {
            targets.addAll(userEmitters.get("ALL"));
        } else if ("ALL".equalsIgnoreCase(targetUser)) {
            for (List<SseEmitter> list : userEmitters.values()) {
                targets.addAll(list);
            }
        }

        for (SseEmitter emitter : targets) {
            try {
                emitter.send(SseEmitter.event().name("notification").data(notif));
            } catch (Exception e) {
                for (Map.Entry<String, List<SseEmitter>> entry : userEmitters.entrySet()) {
                    entry.getValue().remove(emitter);
                }
            }
        }
    }

    public Notification createNotification(String userId, String title, String desc, String type) {
        Notification saved = saveAndBroadcastNotification(userId, title, desc, type);
        dispatchWebPushToSubscribers(saved);
        return saved;
    }

    /**
     * Creates, persists, broadcasts via SSE, and dispatches Web Push once, returning both the saved notification and push count.
     */
    public Map<String, Object> createAndDispatchPush(String userId, String title, String desc, String type) {
        Notification saved = saveAndBroadcastNotification(userId, title, desc, type);
        int sentCount = dispatchWebPushToSubscribers(saved);
        Map<String, Object> result = new HashMap<>();
        result.put("notification", saved);
        result.put("subscribersNotified", sentCount);
        return result;
    }

    private Notification saveAndBroadcastNotification(String userId, String title, String desc, String type) {
        if (userId == null || userId.trim().isEmpty()) {
            userId = "ALL";
        }
        String id = "NOTIF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String timeStr = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd MMM, hh:mm a"));
        Notification notif = new Notification(id, userId, title, desc, timeStr, type);
        notif.setCreatedAt(System.currentTimeMillis());
        notif.setRead(false);
        Notification saved = notificationRepository.save(notif);
        broadcastRealTimeNotification(saved);
        return saved;
    }

    public List<Notification> getNotificationsForUser(String userId) {
        final String cleanUserId = (userId == null || userId.trim().isEmpty() || "null".equalsIgnoreCase(userId) || "undefined".equalsIgnoreCase(userId))
                ? null
                : userId.trim();

        List<String> targetIds;
        if (cleanUserId == null) {
            targetIds = List.of("ALL", "all");
        } else {
            targetIds = List.of(cleanUserId, "ALL", "all");
        }

        List<Notification> notifications = notificationRepository.findByUserIdIn(targetIds);
        return notifications.stream()
                .filter(n -> n != null)
                .filter(n -> {
                    if (cleanUserId != null && n.getDismissedUserIds() != null && n.getDismissedUserIds().contains(cleanUserId)) {
                        return false;
                    }
                    return true;
                })
                .filter(n -> !"freeze".equalsIgnoreCase(n.getType()) && (n.getTitle() == null || !n.getTitle().contains("Fare Locked")))
                .filter(n -> {
                    if ("ALL".equalsIgnoreCase(n.getUserId()) || "all".equalsIgnoreCase(n.getUserId()) || n.getUserId() == null) {
                        String t = n.getTitle() != null ? n.getTitle() : "";
                        String d = n.getDesc() != null ? n.getDesc() : "";
                        if (t.contains("On Time") || t.contains("Boarding underway") || d.contains("Check-in open")
                                || d.contains("Taxiing to gate") || d.contains("cruising altitude") || d.contains("Boarding underway")) {
                            return false;
                        }
                    }
                    return true;
                })
                .sorted((a, b) -> {
                    long t1 = a.getCreatedAt() != null ? a.getCreatedAt() : 0L;
                    long t2 = b.getCreatedAt() != null ? b.getCreatedAt() : 0L;
                    return Long.compare(t2, t1);
                })
                .limit(30)
                .collect(Collectors.toList());
    }

    public void clearAllForUser(String userId) {
        if (userId == null || userId.trim().isEmpty()) return;
        String clean = userId.trim();

        List<Notification> userSpecific = notificationRepository.findByUserId(clean);
        for (Notification n : userSpecific) {
            notificationRepository.deleteById(n.getId());
        }

        List<Notification> allNotifs = notificationRepository.findByUserIdIn(List.of("ALL", "all"));
        for (Notification n : allNotifs) {
            if ("ALL".equalsIgnoreCase(clean)) {
                notificationRepository.deleteById(n.getId());
            } else {
                if (n.getDismissedUserIds() == null) {
                    n.setDismissedUserIds(new ArrayList<>());
                }
                if (!n.getDismissedUserIds().contains(clean)) {
                    n.getDismissedUserIds().add(clean);
                    notificationRepository.save(n);
                }
            }
        }
    }

    public void markAllAsReadForUser(String userId) {
        if (userId == null || userId.trim().isEmpty()) return;
        String clean = userId.trim();

        List<Notification> userSpecific = notificationRepository.findByUserId(clean);
        for (Notification n : userSpecific) {
            n.setRead(true);
            notificationRepository.save(n);
        }

        if ("ALL".equalsIgnoreCase(clean)) {
            List<Notification> allNotifs = notificationRepository.findByUserIdIn(List.of("ALL", "all"));
            for (Notification n : allNotifs) {
                n.setRead(true);
                notificationRepository.save(n);
            }
        }
    }

    public void deleteNotification(String id) {
        deleteNotification(id, null);
    }

    public void deleteNotification(String id, String userId) {
        if (id == null) return;
        java.util.Optional<Notification> opt = notificationRepository.findById(id);
        if (!opt.isPresent()) return;

        Notification notif = opt.get();
        if ("ALL".equalsIgnoreCase(notif.getUserId())) {
            if (userId != null && !userId.trim().isEmpty() && !"ALL".equalsIgnoreCase(userId)) {
                if (notif.getDismissedUserIds() == null) {
                    notif.setDismissedUserIds(new java.util.ArrayList<>());
                }
                if (!notif.getDismissedUserIds().contains(userId.trim())) {
                    notif.getDismissedUserIds().add(userId.trim());
                    notificationRepository.save(notif);
                }
            } else {
                notificationRepository.deleteById(id);
            }
        } else {
            notificationRepository.deleteById(id);
        }
    }
}

