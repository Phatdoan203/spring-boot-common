package com.phat.common.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.phat.common.response.ApiResponse;
import com.phat.common.response.PageResponse;
import com.phat.common.persistence.filter.*;
import com.phat.common.persistence.jdbc.DynamicSqlBuilder;
import com.phat.common.persistence.specification.SpecificationBuilder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.phat.common.persistence.filter.SearchOperator.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DynamicSearchTest {
    @Test
    void preservesSearchInputAndResponseJson() throws Exception {
        var mapper = new ObjectMapper();
        var input = mapper.readValue("""
                {"filter":{"operator":"AND","filters":[{"field":"total","operator":"EQ","value":10}]},
                 "sort":[{"field":"total","direction":"DESC"}],"page":0,"size":20}
                """, SearchRequest.class);
        assertEquals("total", input.getFilter().getFilters().getFirst().getField());
        assertEquals(SortCriteria.Direction.DESC, input.sort().getFirst().direction());
        var json = mapper.valueToTree(ApiResponse.success(new PageResponse<>(List.of("item"), 0, 20, 1)));
        assertEquals("item", json.at("/data/content/0").asText());
        assertEquals(1, json.at("/data/totalElements").asInt());
        assertEquals(4, json.size());
    }

    private final Map<String, SearchField> fields = Map.of(
            "total", new SearchField("amount", Long.class, Set.of(BETWEEN, EQ), true),
            "name", new SearchField("name", String.class, Set.of(LIKE), false),
            "status", new SearchField("status", String.class, Set.of(IN), false));

    @Test
    void jdbcGroupsPredicatesAndBindsAllValues() {
        var input = new SearchRequest(new FilterGroup(LogicalOperator.AND,
                List.of(new SearchCriteria("total", BETWEEN, List.of("10", 20))),
                List.of(new FilterGroup(LogicalOperator.OR, List.of(
                        new SearchCriteria("name", LIKE, "a_%'"),
                        new SearchCriteria("status", IN, List.of("ACTIVE", "PENDING"))), null))),
                List.of(new SortCriteria("total", SortCriteria.Direction.DESC)), 2, 5);
        var result = DynamicSqlBuilder.build(input, fields, "id");
        assertEquals("(amount BETWEEN :commonFilter0 AND :commonFilter1 AND "
                + "(name LIKE :commonFilter2 ESCAPE '!' OR status IN (:commonFilter3)))", result.predicate());
        assertEquals(Map.of("commonFilter0", 10L, "commonFilter1", 20L, "commonFilter2", "%a!_!%'%",
                "commonFilter3", List.of("ACTIVE", "PENDING")), result.filterParameters());
        assertEquals("amount DESC, id ASC", result.orderBy());
        assertEquals(10, result.pageParameters().get("commonOffset"));
        assertEquals(5, result.pageParameters().get("commonLimit"));
    }

    @Test
    void rejectsUnlistedFieldsOperatorsAndMalformedValues() {
        for (var filter : List.of(
                new SearchCriteria("name) OR 1=1", LIKE, "x"),
                new SearchCriteria("name", EQ, "x"),
                new SearchCriteria("total", EQ, 1.5),
                new SearchCriteria("total", EQ, "9223372036854775808"),
                new SearchCriteria("status", IN, List.of()))) {
            var request = request(filter);
            assertThrows(InvalidSearchException.class, () -> DynamicSqlBuilder.build(request, fields, "id"));
        }
        assertThrows(InvalidSearchException.class, () -> DynamicSqlBuilder.build(
                new SearchRequest(null, List.of(new SortCriteria("name", SortCriteria.Direction.ASC)), 0, 10),
                fields, "id"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void jpaComposesConsumerConditionWithTypedFilterAndStableSort() {
        var search = SpecificationBuilder.<Object>build(request(new SearchCriteria("total", EQ, "10")), fields, "id");
        Root<Object> root = stub(Root.class);
        Path<Object> amount = stub(Path.class);
        var cb = stub(CriteriaBuilder.class);
        var filter = stub(Predicate.class);
        var grouped = stub(Predicate.class);
        var custom = stub(Predicate.class);
        var combined = stub(Predicate.class);
        when(root.get("amount")).thenReturn(amount);
        when(cb.equal(amount, 10L)).thenReturn(filter);
        when(cb.and(new Predicate[]{filter})).thenReturn(grouped);
        when(cb.and(grouped, custom)).thenReturn(combined);
        Specification<Object> consumer = (r, query, builder) -> custom;
        assertSame(combined, search.specification().and(consumer).toPredicate(root, null, cb));
        assertTrue(search.pageable().getSort().getOrderFor("id").isAscending());
    }

    private static SearchRequest request(SearchCriteria filter) {
        return new SearchRequest(new FilterGroup(LogicalOperator.AND, List.of(filter), null), null, 0, 10);
    }

    private static <T> T stub(Class<T> type) {
        return mock(type, withSettings().mockMaker(MockMakers.PROXY));
    }
}
