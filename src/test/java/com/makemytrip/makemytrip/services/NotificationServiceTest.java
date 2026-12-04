package com.makemytrip.makemytrip.services;

import com.makemytrip.makemytrip.models.Notification;
import com.makemytrip.makemytrip.models.PushSubscription;
import com.makemytrip.makemytrip.repositories.NotificationRepository;
import com.makemytrip.makemytrip.repositories.PushSubscriptionRepository;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.apache.http.ProtocolVersion;
import org.apache.http.message.BasicHttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.*;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

public class NotificationServiceTest {

    private NotificationService notificationService;
    private TestNotificationRepository notificationRepository;

    private Notification broadcastNotif;
    private Notification userNotif;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationService();
        notificationRepository = new TestNotificationRepository();
        ReflectionTestUtils.setField(notificationService, "notificationRepository", notificationRepository);

        broadcastNotif = new Notification("N-1", "ALL", "Flight AI-202 Delayed", "Delayed by 30 mins", "15 Oct, 07:30 PM", "flight");
        userNotif = new Notification("N-2", "USR-101", "Booking Confirmed", "Your seat is confirmed", "15 Oct, 07:35 PM", "flight");

        notificationRepository.save(broadcastNotif);
        notificationRepository.save(userNotif);
    }

    @Test
    void testGetNotificationsForUser_UsesTargetedLookup() {
        List<Notification> result = notificationService.getNotificationsForUser("USR-101");

        assertNotNull(result);
        assertEquals(2, result.size());
    }

    @Test
    void testDismissBroadcastNotification_DoesNotDeleteFromDatabaseForOthers() {
        notificationService.deleteNotification("N-1", "USR-101");

        assertTrue(notificationRepository.findById("N-1").isPresent());

        assertTrue(broadcastNotif.getDismissedUserIds().contains("USR-101"));
    }

    @Test
    void testGetNotificationsForUser_FiltersOutDismissedBroadcast() {
        broadcastNotif.getDismissedUserIds().add("USR-101");

        List<Notification> result = notificationService.getNotificationsForUser("USR-101");

        assertEquals(1, result.size());
        assertEquals("N-2", result.get(0).getId());
    }

    @Test
    void testDeleteUserSpecificNotification_DeletesFromDatabase() {
        notificationService.deleteNotification("N-2", "USR-101");

        assertFalse(notificationRepository.findById("N-2").isPresent());
    }

    @Test
    void testClearAllForUser_DeletesUserSpecificAndDismissesBroadcast() {
        notificationService.clearAllForUser("USR-101");

        assertFalse(notificationRepository.findById("N-2").isPresent());
        assertTrue(broadcastNotif.getDismissedUserIds().contains("USR-101"));
    }

    @Test
    void testMarkAllAsReadForUser_MarksUserSpecificRead() {
        notificationService.markAllAsReadForUser("USR-101");

        assertTrue(userNotif.isRead());
    }

    @Test
    void testGetPushService_InitializesWithValidVapidKeys() {
        ReflectionTestUtils.setField(notificationService, "vapidPublicKey",
                "BMOICxAqRpN8BuWnuDXbmAF6q4xJ2FQlIfhhTaP10ih4EUxKUzysZWB6EQVE0L6GFlWwzc4zl9TwI4aef05uwiQ");
        ReflectionTestUtils.setField(notificationService, "vapidPrivateKey",
                "Ea8RfNmW7gi6BtfPziDsX6YBZoXg9Jq7yee8nkE-VQ8");
        ReflectionTestUtils.setField(notificationService, "vapidSubject", "mailto:alerts@makemytrip.com");

        PushService service = notificationService.getPushService();
        assertNotNull(service);
    }

    @Test
    void testDispatchWebPushToSubscribers_SendsAndHandlesGone() throws Exception {
        TestPushSubscriptionRepository pushRepo = new TestPushSubscriptionRepository();
        FakePushService fakePushService = new FakePushService(List.of(
                new BasicHttpResponse(new ProtocolVersion("HTTP", 1, 1), 201, "Created"),
                new BasicHttpResponse(new ProtocolVersion("HTTP", 1, 1), 410, "Gone")
        ));

        ReflectionTestUtils.setField(notificationService, "pushSubscriptionRepository", pushRepo);
        ReflectionTestUtils.setField(notificationService, "pushService", fakePushService);

        PushSubscription activeSub = new PushSubscription(
                "PUSH-1", "USR-101", "https://fcm.googleapis.com/fcm/send/active",
                "BMOICxAqRpN8BuWnuDXbmAF6q4xJ2FQlIfhhTaP10ih4EUxKUzysZWB6EQVE0L6GFlWwzc4zl9TwI4aef05uwiQ",
                "dGVzdEF1dGhLZXkxMjM0NQ", "Chrome");
        PushSubscription expiredSub = new PushSubscription(
                "PUSH-2", "USR-101", "https://fcm.googleapis.com/fcm/send/expired",
                "BMOICxAqRpN8BuWnuDXbmAF6q4xJ2FQlIfhhTaP10ih4EUxKUzysZWB6EQVE0L6GFlWwzc4zl9TwI4aef05uwiQ",
                "dGVzdEF1dGhLZXkxMjM0NQ", "Firefox");
        pushRepo.save(activeSub);
        pushRepo.save(expiredSub);

        int sent = notificationService.dispatchWebPushToSubscribers(userNotif);

        assertEquals(1, sent);
        assertEquals(2, fakePushService.sentNotifications.size());
        assertNotNull(activeSub.getLastNotifiedAt());
        assertTrue(pushRepo.findByEndpoint("https://fcm.googleapis.com/fcm/send/active").isPresent());
        assertFalse(pushRepo.findByEndpoint("https://fcm.googleapis.com/fcm/send/expired").isPresent());
    }

    @Test
    void testCreateAndDispatchPush_DispatchesOnce() throws Exception {
        TestPushSubscriptionRepository pushRepo = new TestPushSubscriptionRepository();
        FakePushService fakePushService = new FakePushService(List.of(
                new BasicHttpResponse(new ProtocolVersion("HTTP", 1, 1), 201, "Created")
        ));

        ReflectionTestUtils.setField(notificationService, "pushSubscriptionRepository", pushRepo);
        ReflectionTestUtils.setField(notificationService, "pushService", fakePushService);

        PushSubscription activeSub = new PushSubscription(
                "PUSH-1", "USR-101", "https://fcm.googleapis.com/fcm/send/active",
                "BMOICxAqRpN8BuWnuDXbmAF6q4xJ2FQlIfhhTaP10ih4EUxKUzysZWB6EQVE0L6GFlWwzc4zl9TwI4aef05uwiQ",
                "dGVzdEF1dGhLZXkxMjM0NQ", "Chrome");
        pushRepo.save(activeSub);

        Map<String, Object> result = notificationService.createAndDispatchPush("USR-101", "Gate Changed", "Now B4", "flight");

        assertNotNull(result.get("notification"));
        assertEquals(1, result.get("subscribersNotified"));
        assertEquals(1, fakePushService.sentNotifications.size());
    }

    static class FakePushService extends PushService {
        private final Queue<HttpResponse> responses;
        final List<nl.martijndwars.webpush.Notification> sentNotifications = new ArrayList<>();

        FakePushService(List<HttpResponse> responses) {
            this.responses = new LinkedList<>(responses);
        }

        @Override
        public HttpResponse send(nl.martijndwars.webpush.Notification notification) {
            sentNotifications.add(notification);
            return responses.poll();
        }
    }

    static class TestPushSubscriptionRepository implements PushSubscriptionRepository {
        Map<String, PushSubscription> byEndpoint = new LinkedHashMap<>();

        @Override
        public List<PushSubscription> findByUserId(String userId) {
            List<PushSubscription> res = new ArrayList<>();
            for (PushSubscription s : byEndpoint.values()) {
                if (userId != null && userId.equalsIgnoreCase(s.getUserId())) res.add(s);
            }
            return res;
        }

        @Override
        public List<PushSubscription> findByActiveTrue() {
            List<PushSubscription> res = new ArrayList<>();
            for (PushSubscription s : byEndpoint.values()) {
                if (s.isActive()) res.add(s);
            }
            return res;
        }

        @Override
        public Optional<PushSubscription> findByEndpoint(String endpoint) {
            return Optional.ofNullable(byEndpoint.get(endpoint));
        }

        @Override
        public void deleteByEndpoint(String endpoint) {
            byEndpoint.remove(endpoint);
        }

        @Override
        public <S extends PushSubscription> S save(S entity) {
            byEndpoint.put(entity.getEndpoint(), entity);
            return entity;
        }

        @Override public <S extends PushSubscription> List<S> saveAll(Iterable<S> entities) { return null; }
        @Override public Optional<PushSubscription> findById(String s) { return Optional.empty(); }
        @Override public boolean existsById(String s) { return false; }
        @Override public List<PushSubscription> findAll() { return new ArrayList<>(byEndpoint.values()); }
        @Override public List<PushSubscription> findAllById(Iterable<String> strings) { return null; }
        @Override public long count() { return byEndpoint.size(); }
        @Override public void deleteById(String s) {}
        @Override public void delete(PushSubscription entity) { byEndpoint.remove(entity.getEndpoint()); }
        @Override public void deleteAllById(Iterable<? extends String> strings) {}
        @Override public void deleteAll(Iterable<? extends PushSubscription> entities) {}
        @Override public void deleteAll() { byEndpoint.clear(); }
        @Override public List<PushSubscription> findAll(Sort sort) { return null; }
        @Override public Page<PushSubscription> findAll(Pageable pageable) { return null; }
        @Override public <S extends PushSubscription> S insert(S entity) { return save(entity); }
        @Override public <S extends PushSubscription> List<S> insert(Iterable<S> entities) { return null; }
        @Override public <S extends PushSubscription> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends PushSubscription> List<S> findAll(Example<S> example) { return null; }
        @Override public <S extends PushSubscription> List<S> findAll(Example<S> example, Sort sort) { return null; }
        @Override public <S extends PushSubscription> Page<S> findAll(Example<S> example, Pageable pageable) { return null; }
        @Override public <S extends PushSubscription> long count(Example<S> example) { return 0; }
        @Override public <S extends PushSubscription> boolean exists(Example<S> example) { return false; }
        @Override public <S extends PushSubscription, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
    }

    static class TestNotificationRepository implements NotificationRepository {
        Map<String, Notification> db = new HashMap<>();

        @Override
        public List<Notification> findByUserIdOrUserId(String userId, String global) {
            List<Notification> res = new ArrayList<>();
            for (Notification n : db.values()) {
                if ((userId != null && userId.equalsIgnoreCase(n.getUserId())) ||
                    (global != null && global.equalsIgnoreCase(n.getUserId()))) {
                    res.add(n);
                }
            }
            return res;
        }

        @Override
        public List<Notification> findByUserId(String userId) {
            List<Notification> res = new ArrayList<>();
            for (Notification n : db.values()) {
                if (userId != null && userId.equalsIgnoreCase(n.getUserId())) {
                    res.add(n);
                }
            }
            return res;
        }

        @Override
        public List<Notification> findByUserIdIn(List<String> userIds) {
            List<Notification> res = new ArrayList<>();
            for (Notification n : db.values()) {
                if (userIds.stream().anyMatch(uid -> uid.equalsIgnoreCase(n.getUserId()))) {
                    res.add(n);
                }
            }
            return res;
        }

        @Override
        public <S extends Notification> S save(S entity) {
            db.put(entity.getId(), entity);
            return entity;
        }

        @Override
        public Optional<Notification> findById(String s) {
            return Optional.ofNullable(db.get(s));
        }

        @Override
        public void deleteById(String s) {
            db.remove(s);
        }

        @Override public <S extends Notification> List<S> saveAll(Iterable<S> entities) { return null; }
        @Override public boolean existsById(String s) { return db.containsKey(s); }
        @Override public List<Notification> findAll() { return new ArrayList<>(db.values()); }
        @Override public List<Notification> findAllById(Iterable<String> strings) { return null; }
        @Override public long count() { return db.size(); }
        @Override public void delete(Notification entity) { db.remove(entity.getId()); }
        @Override public void deleteAllById(Iterable<? extends String> strings) {}
        @Override public void deleteAll(Iterable<? extends Notification> entities) {}
        @Override public void deleteAll() { db.clear(); }
        @Override public List<Notification> findAll(Sort sort) { return null; }
        @Override public Page<Notification> findAll(Pageable pageable) { return null; }
        @Override public <S extends Notification> S insert(S entity) { return save(entity); }
        @Override public <S extends Notification> List<S> insert(Iterable<S> entities) { return null; }
        @Override public <S extends Notification> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends Notification> List<S> findAll(Example<S> example) { return null; }
        @Override public <S extends Notification> List<S> findAll(Example<S> example, Sort sort) { return null; }
        @Override public <S extends Notification> Page<S> findAll(Example<S> example, Pageable pageable) { return null; }
        @Override public <S extends Notification> long count(Example<S> example) { return 0; }
        @Override public <S extends Notification> boolean exists(Example<S> example) { return false; }
        @Override public <S extends Notification, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
    }
}

