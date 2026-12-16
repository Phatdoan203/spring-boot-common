package com.phat.common.persistence;

import com.phat.common.persistence.auditing.CurrentUserAuditor;
import com.phat.common.core.exception.MissingVersionException;
import com.phat.common.core.exception.OptimisticConflictException;
import com.phat.common.persistence.jpa.BaseJpaRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.Metamodel;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.persistence.metamodel.Type;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BaseJpaRepositoryTest {
    static class Versioned {
        private Long revision = 2L;
    }
    static class Item extends Versioned {}

    private static <T> T stub(Class<T> type) {
        return mock(type, withSettings().mockMaker(MockMakers.PROXY));
    }

    @Test
    void trustedActorIsOptional() {
        assertEquals(Optional.of("staff"), new CurrentUserAuditor(() -> "staff").getCurrentAuditor());
        assertTrue(new CurrentUserAuditor(() -> " ").getCurrentAuditor().isEmpty());
        assertTrue(new CurrentUserAuditor(() -> null).getCurrentAuditor().isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updatesManagedEntityAndChecksInheritedVersion() throws Exception {
        var em = stub(EntityManager.class);
        // Spring Data unwraps JDK proxies while identifying the persistence provider.
        var factory = mock(EntityManagerFactory.class, withSettings().mockMaker(MockMakers.SUBCLASS));
        var util = stub(PersistenceUnitUtil.class);
        var model = stub(Metamodel.class);
        EntityType<Item> itemType = stub(EntityType.class);
        Type<UUID> idType = stub(Type.class);
        SingularAttribute<Item, UUID> id = stub(SingularAttribute.class);
        when(em.getDelegate()).thenReturn(em);
        when(em.getEntityManagerFactory()).thenReturn(factory);
        when(factory.getPersistenceUnitUtil()).thenReturn(util);
        when(em.getMetamodel()).thenReturn(model);
        when(model.managedType(Item.class)).thenReturn(itemType);
        when(model.entity(Item.class)).thenReturn(itemType);
        when(itemType.getJavaType()).thenReturn(Item.class);
        when(itemType.hasSingleIdAttribute()).thenReturn(true);
        doReturn(idType).when(itemType).getIdType();
        when(idType.getJavaType()).thenReturn(UUID.class);
        when(idType.getPersistenceType()).thenReturn(Type.PersistenceType.BASIC);
        doReturn(id).when(itemType).getId(UUID.class);
        when(id.getName()).thenReturn("key");

        var repository = new BaseJpaRepository<Item, UUID>(Item.class, em) {};
        var item = new Item();
        var key = UUID.randomUUID();
        assertSame(item, repository.insert(item));
        verify(em).persist(item);
        assertThrows(IllegalArgumentException.class, () -> repository.update(key, item));
        when(em.contains(item)).thenReturn(true);
        when(util.getIdentifier(item)).thenReturn(key);
        assertThrows(IllegalArgumentException.class, () -> repository.update(UUID.randomUUID(), item));
        assertSame(item, repository.update(key, item));
        repository.checkUpdateVersion(item, null);
        verify(em, times(2)).flush();
        verify(em, never()).merge(any());

        SingularAttribute<Item, Long> version = stub(SingularAttribute.class);
        when(version.isVersion()).thenReturn(true);
        when(version.getJavaMember()).thenReturn(Versioned.class.getDeclaredField("revision"));
        when(itemType.getSingularAttributes()).thenReturn(Set.of(id, version));
        var versioned = new BaseJpaRepository<Item, UUID>(Item.class, em) {};
        versioned.checkUpdateVersion(item, 2L);
        versioned.checkUpdateVersion(item, 2); // JSON bound to Object or Integer
        assertThrows(OptimisticConflictException.class, () -> versioned.checkUpdateVersion(item, 2.5));
        assertThrows(OptimisticConflictException.class, () -> versioned.checkUpdateVersion(item, "2"));
        assertThrows(MissingVersionException.class, () -> versioned.checkUpdateVersion(item, null));
        assertThrows(OptimisticConflictException.class, () -> versioned.checkUpdateVersion(item, 1L));
        var race = new OptimisticLockException("provider details");
        doThrow(race).when(em).flush();
        assertSame(race, assertThrows(OptimisticConflictException.class,
                () -> versioned.update(key, item)).getCause());
    }
}
