package com.utp;

import com.utp.model.dto.TmdbDetailsDTO;
import com.utp.model.dto.TmdbGenreDTO;
import com.utp.model.dto.TmdbProviderDTO;
import com.utp.model.dto.TmdbTitleDTO;
import com.utp.service.ApiException;
import com.utp.service.TmdbService;
import com.utp.web.bean.DiscoveryBean;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiscoveryBeanTest {
    @Test void providerErrorSurvivesSuccessfulEmptySearch() throws Exception {
        DiscoveryBean bean = createBean(new StubTmdbService(ApiException.Kind.RATE_LIMIT, null, null));
        bean.init();
        assertEquals("discovery.error.rateLimit", bean.getErrorKey());
        assertFalse(bean.isSearchError());
        assertTrue(bean.getTitles().isEmpty());
    }

    @Test void genreErrorIsVisibleWhenSearchReturnsNoResults() throws Exception {
        StubTmdbService service = new StubTmdbService(null, ApiException.Kind.TIMEOUT, null);
        DiscoveryBean bean = createBean(service);
        bean.init();
        assertEquals("discovery.error.timeout", bean.getErrorKey());
        assertFalse(bean.isSearchError());
    }

    @Test void emptySearchIsNotTreatedAsAnApiFailure() throws Exception {
        DiscoveryBean bean = createBean(new StubTmdbService(null, null, null));
        bean.init();
        assertNull(bean.getErrorKey());
        assertFalse(bean.isSearchError());
        assertTrue(bean.getTitles().isEmpty());
    }

    @Test void searchFailureRemainsDistinctFromAnEmptyResult() throws Exception {
        DiscoveryBean bean = createBean(new StubTmdbService(null, null, ApiException.Kind.UNAUTHORIZED));
        bean.init();
        assertEquals("discovery.error.unauthorized", bean.getErrorKey());
        assertTrue(bean.isSearchError());
    }

    private DiscoveryBean createBean(TmdbService service) throws Exception {
        DiscoveryBean bean = new DiscoveryBean();
        Field field = DiscoveryBean.class.getDeclaredField("tmdbService");
        field.setAccessible(true);
        field.set(bean, service);
        return bean;
    }

    private static final class StubTmdbService extends TmdbService {
        private final ApiException.Kind providerFailure;
        private final ApiException.Kind genreFailure;
        private final ApiException.Kind searchFailure;

        private StubTmdbService(ApiException.Kind providerFailure,
                                ApiException.Kind genreFailure,
                                ApiException.Kind searchFailure) {
            super(URI.create("http://127.0.0.1:1/3/"), "fixture-token", true, HttpClient.newHttpClient(), 1);
            this.providerFailure = providerFailure;
            this.genreFailure = genreFailure;
            this.searchFailure = searchFailure;
        }

        @Override public boolean isFeatureEnabled() { return true; }
        @Override public boolean isConfigured() { return true; }

        @Override public List<TmdbProviderDTO> providers() throws ApiException {
            if (providerFailure != null) throw new ApiException(providerFailure, "fixture failure");
            return List.of();
        }

        @Override public List<TmdbGenreDTO> genres(String filter) throws ApiException {
            if (genreFailure != null) throw new ApiException(genreFailure, "fixture failure");
            return List.of();
        }

        @Override public List<TmdbTitleDTO> discover(String filter, String query, int page,
                String providerId, String genreSelection, String year, double minRating) throws ApiException {
            if (searchFailure != null) throw new ApiException(searchFailure, "fixture failure");
            return List.of();
        }

        @Override public TmdbDetailsDTO details(TmdbTitleDTO title) throws ApiException {
            return null;
        }
    }
}