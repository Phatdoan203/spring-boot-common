package com.phat.common.fixture;

import java.util.Objects;

import com.phat.common.controller.BaseController;
import com.phat.common.core.exception.ResourceNotFoundException;
import com.phat.common.core.exception.OptimisticConflictException;
import com.phat.common.persistence.BaseRepository;
import com.phat.common.response.PageResponse;
import com.phat.common.service.BaseService;
import com.phat.common.service.CachedBaseService;
import com.phat.common.service.VersionedUpdate;
import com.phat.common.redis.CacheService;
import org.mockito.MockMakers;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CrudTest {
    static final class Item {
        private final long id;
        private final String name;
        private final String internal;

        Item(long id, String name, String internal) {
            this.id = id;
            this.name = name;
            this.internal = internal;
        }

        long id() {
            return id;
        }

        String name() {
            return name;
        }

        String internal() {
            return internal;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Item other
                    && id == other.id
                    && Objects.equals(name, other.name)
                    && Objects.equals(internal, other.internal);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, name, internal);
        }
    }
    static final class View {
        private final long id;
        private final String name;

        View(long id, String name) {
            this.id = id;
            this.name = name;
        }

        long id() {
            return id;
        }

        String name() {
            return name;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof View other
                    && id == other.id
                    && Objects.equals(name, other.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, name);
        }
    }

    static class Store implements BaseRepository<Item, Long> {
        final TreeMap<Long, Item> items = new TreeMap<>();
        public Optional<Item> findById(Long id) { return Optional.ofNullable(items.get(id)); }
        public PageResponse<Item> findPage(int page, int size) {
            return new PageResponse<>(items.values().stream().skip((long) page * size).limit(size).toList(),
                    page, size, items.size());
        }
        public Item insert(Item item) { items.put(item.id(), item); return item; }
        public Item update(Long id, Item item) { items.replace(id, item); return item; }
        public boolean remove(Long id) { return items.remove(id) != null; }
    }

    static class Service extends BaseService<Item, Long, String, String, View> {
        long sequence;
        Service(Store store) { super(store); }
        protected Item createEntity(String name) { return new Item(++sequence, name, "private"); }
        protected Item updateEntity(Item item, String name) { return new Item(item.id(), name, item.internal()); }
        protected View toResponse(Item item) { return new View(item.id(), item.name()); }
    }

    @RestController
    @RequestMapping("/items")
    static class Controller extends BaseController<Long, String, String, View> {
        Controller(Service service) { super(service); }
    }

    private final Controller controller = new Controller(new Service(new Store()));

    @Test
    void staleUpdateIsRejectedBeforeMappingAndReportsConflict() {
        final class Edit implements VersionedUpdate {
            private final String name;
            private final Long version;

            Edit(String name, Long version) {
                this.name = name;
                this.version = version;
            }

            String name() {
                return name;
            }

            @Override
            public Long version() {
                return version;
            }

            @Override
            public boolean equals(Object value) {
                return value instanceof Edit other
                        && Objects.equals(name, other.name)
                        && Objects.equals(version, other.version);
            }

            @Override
            public int hashCode() {
                return Objects.hash(name, version);
            }
        }
        var store = new Store() {
            @Override public void checkUpdateVersion(Item current, Object expectedVersion) {
                if (!Long.valueOf(2).equals(expectedVersion)) throw new OptimisticConflictException();
            }
        };
        store.insert(new Item(1L, "current", "private"));
        var service = new BaseService<Item, Long, String, Edit, View>(store) {
            protected Item createEntity(String name) { throw new UnsupportedOperationException(); }
            protected Item updateEntity(Item item, Edit request) {
                assertEquals(2L, request.version());
                return new Item(item.id(), request.name(), item.internal());
            }
            protected View toResponse(Item item) { return new View(item.id(), item.name()); }
        };
        assertThrows(OptimisticConflictException.class, () -> service.update(1L, new Edit("stale", 1L)));
        assertEquals("current", service.get(1L).name());
        assertEquals("new", service.update(1L, new Edit("new", 2L)).name());
    }

    @Test
    void cachedServiceUsesScopedKeyAndInvalidatesOnlyOnSuccessfulWrites() {
        var cache = mock(CacheService.class, withSettings().mockMaker(MockMakers.PROXY));
        var store = new Store();
        var service = new CachedBaseService<Item, Long, String, String, View>(store, cache, "items", View.class) {
            protected String cacheKey(Long id) { return "tenant-a:" + id; }
            protected Long idOf(View view) { return view.id(); }
            protected Item createEntity(String name) { return new Item(1, name, "private"); }
            protected Item updateEntity(Item item, String name) { return new Item(item.id(), name, item.internal()); }
            protected View toResponse(Item item) { return new View(item.id(), item.name()); }
        };
        var cached = new View(1, "cached");
        when(cache.getOrLoad(eq("items"), eq("tenant-a:1"), eq(View.class), any())).thenReturn(cached);
        service.create("first");
        assertSame(cached, service.get(1L));
        service.update(1L, "new");
        service.delete(1L);
        assertThrows(ResourceNotFoundException.class, () -> service.delete(1L));
        verify(cache, times(3)).evict("items", "tenant-a:1");
    }

    @Test
    void springDiscoversFiveInheritedRoutesOnConcreteController() {
        try (var context = new GenericApplicationContext()) {
            context.registerBean(Controller.class, () -> controller);
            context.registerBean(RequestMappingHandlerMapping.class);
            context.refresh();
            var routes = context.getBean(RequestMappingHandlerMapping.class).getHandlerMethods();
            assertEquals(5, routes.size());
            assertTrue(routes.keySet().stream().allMatch(route -> route.getPatternValues().stream()
                    .allMatch(path -> path.equals("/items") || path.equals("/items/{id}"))));
        }
    }

    @Test
    void lifecycleReturnsDtosAndCorrectHttpStatus() {
        var created = controller.create("first");
        assertEquals(201, created.getStatusCode().value());
        assertEquals(new View(1, "first"), created.getBody().data());
        controller.create("second");
        var page = controller.list(1, 1).data();
        assertEquals(2, page.totalElements());
        assertEquals(new View(2, "second"), page.content().getFirst());
        assertEquals(new View(1, "changed"), controller.update(1L, "changed").data());
        assertEquals("changed", controller.get(1L).data().name());
        var deleted = controller.delete(1L);
        assertEquals(204, deleted.getStatusCode().value());
        assertNull(deleted.getBody());
        assertThrows(ResourceNotFoundException.class, () -> controller.get(1L));
        assertThrows(ResourceNotFoundException.class, () -> controller.update(1L, "missing"));
        assertThrows(ResourceNotFoundException.class, () -> controller.delete(1L));
    }

    @Test
    void rejectsInvalidPageAndSize() {
        assertThrows(IllegalArgumentException.class, () -> controller.list(-1, 10));
        assertThrows(IllegalArgumentException.class, () -> controller.list(0, 0));
        assertThrows(IllegalArgumentException.class, () -> controller.list(0, 101));
        assertThrows(IllegalArgumentException.class, () -> controller.list(Integer.MAX_VALUE, 20));
    }
}
