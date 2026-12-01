package com.utp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.utp.config.AppConfig;
import com.utp.model.dto.TmdbDetailsDTO;
import com.utp.model.dto.TmdbGenreDTO;
import com.utp.model.dto.TmdbProviderDTO;
import com.utp.model.dto.TmdbTitleDTO;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Isolated, read-only TMDB client. No response is persisted or mixed with store products. */
@ApplicationScoped
public class TmdbService {
    private static final URI OFFICIAL_API = URI.create("https://api.themoviedb.org/3/");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long RESULT_TTL_MS = 10 * 60 * 1000L;
    private static final long CONFIG_TTL_MS = 24 * 60 * 60 * 1000L;
    private final URI apiBase;
    private final String token;
    private final boolean enabled;
    private final int timeoutSeconds;
    private final HttpClient client;
    private final ConcurrentHashMap<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private volatile JsonNode imageConfig;
    private volatile long imageConfigUntil;

    public TmdbService() {
        this(OFFICIAL_API, AppConfig.get("TMDB_READ_TOKEN", ""),
                Boolean.parseBoolean(AppConfig.get("datebayo.tmdb.enabled", "true")),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(
                        AppConfig.getInt("datebayo.tmdb.timeout.seconds", 8)))
                        .followRedirects(HttpClient.Redirect.NEVER).build(),
                AppConfig.getInt("datebayo.tmdb.timeout.seconds", 8));
    }

    TmdbService(URI apiBase, String token, boolean enabled, HttpClient client, int timeoutSeconds) {
        this.apiBase = apiBase;
        this.token = token == null ? "" : token.trim();
        this.enabled = enabled;
        this.client = client;
        this.timeoutSeconds = Math.max(1, Math.min(timeoutSeconds, 20));
    }

    public boolean isFeatureEnabled() { return enabled; }
    public boolean isConfigured() { return enabled && !token.isBlank(); }

    public List<TmdbTitleDTO> discover(String filter, String query, int page) throws ApiException {
        return discover(filter, query, page, "", "", "", 0);
    }

    /** Uses TMDB's discover filters; text searches are refined against real search/provider responses. */
    public List<TmdbTitleDTO> discover(String filter, String query, int page, String providerId,
                                       String genreSelection, String year, double minRating) throws ApiException {
        ensureReady();
        String type = normalizeFilter(filter);
        int safePage = Math.max(1, Math.min(page, 500));
        String q = query == null ? "" : query.trim();
        if (q.length() > 100) q = q.substring(0, 100);
        String safeProvider = providerId != null && providerId.matches("\\d{1,8}") ? providerId : "";
        String safeYear = year != null && year.matches("(?:18|19|20|21)\\d{2}") ? year : "";
        double safeRating = Double.isFinite(minRating) ? Math.max(0, Math.min(minRating, 10)) : 0;
        String[] genre = parseGenreSelection(genreSelection);
        if ("all".equals(type) && genre[0] != null) type = genre[0];
        List<TmdbTitleDTO> out = new ArrayList<>();
        if (!q.isBlank()) {
            String endpoint = switch (type) {
                case "movie" -> "search/movie";
                case "tv", "anime" -> "search/tv";
                default -> "search/multi";
            };
            Map<String,String> params = params("language", "es-PE", "query", q, "page", String.valueOf(safePage),
                    "include_adult", "false", "region", "PE");
            appendResults(out, request(endpoint, params, RESULT_TTL_MS), type, genre[1], safeYear,
                    safeRating, safeProvider);
            out.sort(Comparator.comparingDouble(TmdbTitleDTO::getPopularity).reversed());
            return List.copyOf(out);
        }
        if ("movie".equals(type) || "tv".equals(type) || "anime".equals(type)) {
            appendDiscoverResults(out, type, safePage, safeProvider, genre[0], genre[1], safeYear, safeRating);
        } else {
            appendDiscoverResults(out, "movie", safePage, safeProvider, genre[0], genre[1], safeYear, safeRating);
            appendDiscoverResults(out, "tv", safePage, safeProvider, genre[0], genre[1], safeYear, safeRating);
            out.sort(Comparator.comparingDouble(TmdbTitleDTO::getPopularity).reversed());
        }
        return List.copyOf(out);
    }

    private void appendDiscoverResults(List<TmdbTitleDTO> out, String type, int page, String providerId,
                                       String genreType, String genreId, String year, double minRating) throws ApiException {
        boolean anime = "anime".equals(type);
        String media = anime ? "tv" : type;
        Map<String,String> query = params("language", "es-PE", "page", String.valueOf(page),
                "sort_by", "popularity.desc", "include_adult", "false", "watch_region", "PE");
        if (!providerId.isBlank()) query.put("with_watch_providers", providerId);
        if (!genreId.isBlank() && (genreType == null || media.equals(genreType))) {
            query.put("with_genres", anime && !"16".equals(genreId) ? "16," + genreId : genreId);
        } else if (anime) query.put("with_genres", "16");
        if (anime) {
            query.put("with_origin_country", "JP");
            query.put("with_original_language", "ja");
        }
        if (!year.isBlank()) query.put("movie".equals(media) ? "primary_release_year" : "first_air_date_year", year);
        if (minRating > 0) query.put("vote_average.gte", String.valueOf(minRating));
        if ("movie".equals(media)) query.put("region", "PE");
        appendResults(out, request("discover/" + media, query, RESULT_TTL_MS), anime ? "anime" : media,
                "", "", 0, "");
    }

    /** Provider logos and names are fetched from TMDB's region-specific provider catalogue. */
    public List<TmdbProviderDTO> providers() throws ApiException {
        ensureReady();
        Map<String,TmdbProviderDTO> unique = new LinkedHashMap<>();
        for (String media : List.of("movie", "tv")) {
            JsonNode nodes = request("watch/providers/" + media,
                    params("watch_region", "PE", "language", "es-PE"), CONFIG_TTL_MS).path("results");
            if (!nodes.isArray()) throw new ApiException(ApiException.Kind.BAD_RESPONSE, "TMDB provider list is missing");
            for (JsonNode node : nodes) {
                String id = text(node, "provider_id");
                String name = text(node, "provider_name");
                String logoPath = text(node, "logo_path");
                if (!id.isBlank() && !name.isBlank() && !logoPath.isBlank()) {
                    unique.putIfAbsent(id, new TmdbProviderDTO(id, name, imageUrl(logoPath, "logo_sizes"), ""));
                }
            }
        }
        return unique.values().stream()
                .sorted(Comparator.comparingInt((TmdbProviderDTO provider) -> providerPriority(provider.getName()))
                        .thenComparing(TmdbProviderDTO::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static int providerPriority(String providerName) {
        String normalized = providerName == null ? "" : providerName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (normalized.contains("netflix")) return 0;
        if (normalized.contains("primevideo")) return 1;
        if (normalized.contains("disney")) return 2;
        if (normalized.contains("hbomax") || normalized.equals("max")) return 3;
        if (normalized.contains("crunchyroll")) return 4;
        if (normalized.startsWith("vix")) return 5;
        return 6;
    }
    /** Returns the current official genre list for movie, TV or both endpoints. */
    public List<TmdbGenreDTO> genres(String filter) throws ApiException {
        ensureReady();
        String type = normalizeFilter(filter);
        List<String> mediaTypes = "movie".equals(type) ? List.of("movie")
                : ("tv".equals(type) || "anime".equals(type)) ? List.of("tv") : List.of("movie", "tv");
        List<TmdbGenreDTO> result = new ArrayList<>();
        for (String media : mediaTypes) {
            JsonNode nodes = request("genre/" + media + "/list", params("language", "es-PE"), CONFIG_TTL_MS)
                    .path("genres");
            if (!nodes.isArray()) throw new ApiException(ApiException.Kind.BAD_RESPONSE, "TMDB genre list is missing");
            for (JsonNode node : nodes) {
                String id = text(node, "id");
                String name = text(node, "name");
                if (!id.isBlank() && !name.isBlank()) result.add(new TmdbGenreDTO(id, name, media));
            }
        }
        result.sort(Comparator.comparing(TmdbGenreDTO::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(TmdbGenreDTO::getMediaType));
        return List.copyOf(result);
    }

    public TmdbDetailsDTO details(TmdbTitleDTO selected) throws ApiException {
        ensureReady();
        if (selected == null || selected.getId() <= 0
                || !Set.of("movie", "tv").contains(selected.getMediaType())) {
            throw new ApiException(ApiException.Kind.INVALID_INPUT, "Invalid title selection");
        }
        String kind = selected.getMediaType();
        JsonNode raw = request(kind + "/" + selected.getId(), params("language","es-PE"), RESULT_TTL_MS);
        TmdbTitleDTO title = toTitle(raw, kind);
        List<String> genres = new ArrayList<>();
        JsonNode genreNodes = raw.path("genres");
        if (genreNodes.isArray()) for (JsonNode g : genreNodes) {
            String name = text(g, "name");
            if (!name.isBlank()) genres.add(name);
        }
        Integer runtime = null;
        if (raw.path("runtime").canConvertToInt() && raw.path("runtime").asInt() > 0) runtime = raw.path("runtime").asInt();
        else if (raw.path("episode_run_time").isArray() && !raw.path("episode_run_time").isEmpty()
                && raw.path("episode_run_time").get(0).canConvertToInt()) runtime = raw.path("episode_run_time").get(0).asInt();
        JsonNode providerResponse = request(kind + "/" + selected.getId() + "/watch/providers", Map.of(), RESULT_TTL_MS);
        JsonNode pe = providerResponse.path("results").path("PE");
        boolean known = !pe.isMissingNode() && !pe.isNull();
        return new TmdbDetailsDTO(title, runtime, genres, parseProviders(pe), known, text(pe, "link"));
    }

    private void ensureReady() throws ApiException {
        if (!enabled) throw new ApiException(ApiException.Kind.UNAUTHORIZED, "Feature disabled");
        if (token.isBlank()) throw new ApiException(ApiException.Kind.UNAUTHORIZED, "TMDB token is not configured");
    }

    private JsonNode request(String path, Map<String,String> params, long ttlMillis) throws ApiException {
        String query = params.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue())).reduce((a,b) -> a + "&" + b).orElse("");
        String cacheKey = path + (query.isEmpty() ? "" : "?" + query);
        long now = System.currentTimeMillis();
        CacheEntry cached = cache.get(cacheKey);
        if (cached != null && cached.expiresAt > now) return cached.json;
        URI uri;
        try { uri = URI.create(apiBase.toString() + path + (query.isEmpty() ? "" : "?" + query)); }
        catch (IllegalArgumentException e) { throw new ApiException(ApiException.Kind.INVALID_INPUT, "Invalid TMDB request", e); }
        HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Accept", "application/json").header("Authorization", "Bearer " + token)
                .header("User-Agent", "DatebayoHub-Academic/1.0").GET().build();
        try {
            HttpResponse<String> response = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status != 200) {
                ApiException.Kind kind = status == 400 || status == 422 ? ApiException.Kind.INVALID_INPUT
                        : status == 401 || status == 403 ? ApiException.Kind.UNAUTHORIZED
                        : status == 404 ? ApiException.Kind.NOT_FOUND
                        : status == 429 ? ApiException.Kind.RATE_LIMIT : ApiException.Kind.SERVER_ERROR;
                throw new ApiException(kind, "TMDB HTTP " + status);
            }
            JsonNode json;
            try { json = JSON.readTree(response.body()); }
            catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new ApiException(ApiException.Kind.BAD_RESPONSE, "TMDB returned invalid JSON", e);
            }
            if (json == null || !json.isObject()) throw new ApiException(ApiException.Kind.BAD_RESPONSE, "Invalid TMDB JSON");
            cache.put(cacheKey, new CacheEntry(json, now + ttlMillis));
            if (cache.size() > 300) {
                cache.entrySet().removeIf(e -> e.getValue().expiresAt <= now);
                if (cache.size() > 300) cache.clear();
            }
            return json;
        } catch (HttpTimeoutException e) {
            throw new ApiException(ApiException.Kind.TIMEOUT, "TMDB request timed out", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ApiException.Kind.NO_CONNECTION, "TMDB request interrupted", e);
        } catch (IOException e) {
            throw new ApiException(ApiException.Kind.NO_CONNECTION, "TMDB connection failed", e);
        }
    }

    private JsonNode imageConfiguration() throws ApiException {
        long now = System.currentTimeMillis();
        JsonNode local = imageConfig;
        if (local != null && imageConfigUntil > now) return local;
        synchronized (this) {
            if (imageConfig != null && imageConfigUntil > now) return imageConfig;
            JsonNode config = request("configuration", Map.of(), CONFIG_TTL_MS).path("images");
            if (config.isMissingNode() || config.path("secure_base_url").asText("").isBlank())
                throw new ApiException(ApiException.Kind.BAD_RESPONSE, "TMDB image configuration is incomplete");
            imageConfig = config;
            imageConfigUntil = now + CONFIG_TTL_MS;
            return config;
        }
    }

    private String imageUrl(String path, String sizeKey) throws ApiException {
        if (path == null || path.isBlank() || !path.startsWith("/")) return "";
        JsonNode config = imageConfiguration();
        String size = "original";
        JsonNode sizes = config.path(sizeKey);
        if (sizes.isArray()) for (JsonNode candidate : sizes) {
            String value = candidate.asText("");
            if (value.equals("w500") || value.equals("w780") || value.equals("w92")) { size = value; break; }
        }
        String base = config.path("secure_base_url").asText("");
        return base + size + path;
    }

    private List<TmdbProviderDTO> parseProviders(JsonNode pe) throws ApiException {
        if (pe == null || pe.isMissingNode() || pe.isNull()) return List.of();
        Map<String,TmdbProviderDTO> unique = new LinkedHashMap<>();
            addProviders(unique, pe.path("flatrate"), "subscription");
        addProviders(unique, pe.path("free"), "free");
        addProviders(unique, pe.path("ads"), "ads");
        addProviders(unique, pe.path("rent"), "rent");
        addProviders(unique, pe.path("buy"), "buy");
        return List.copyOf(unique.values());
    }

    private void addProviders(Map<String,TmdbProviderDTO> target, JsonNode nodes, String category) throws ApiException {
        if (!nodes.isArray()) return;
        for (JsonNode node : nodes) {
            String name = text(node,"provider_name");
            String logo = imageUrl(text(node,"logo_path"), "logo_sizes");
            String id = text(node,"provider_id");
            if (!name.isBlank()) target.putIfAbsent(id, new TmdbProviderDTO(id, name, logo, category));
        }
    }

    private void appendResults(List<TmdbTitleDTO> output, JsonNode response, String requestedType,
                               String genreId, String year, double minRating, String providerId) throws ApiException {
        JsonNode results = response.path("results");
        if (!results.isArray()) throw new ApiException(ApiException.Kind.BAD_RESPONSE, "TMDB results array is missing");
        for (JsonNode item : results) {
            String actual = text(item,"media_type");
            if (actual.isBlank()) actual = requestedType.equals("anime") ? "tv" : requestedType;
            if (!actual.equals("movie") && !actual.equals("tv")) continue; // /search/multi never exposes people
            if ("anime".equals(requestedType)) {
                boolean animation = false;
                JsonNode ids = item.path("genre_ids");
                if (ids.isArray()) for (JsonNode id : ids) if (id.asInt() == 16) animation = true;
                if (!animation || !"ja".equalsIgnoreCase(text(item,"original_language"))) continue;
                actual = "tv";
            }
            if (!genreId.isBlank() && !hasGenre(item.path("genre_ids"), genreId)) continue;
            String date = text(item, actual.equals("movie") ? "release_date" : "first_air_date");
            if (!year.isBlank() && !date.startsWith(year)) continue;
            if (minRating > 0 && item.path("vote_average").asDouble(0) < minRating) continue;
            if (!providerId.isBlank() && !isAvailableFromProvider(actual, item.path("id").asLong(), providerId)) continue;
            output.add(toTitle(item, actual));
        }
    }

    private boolean isAvailableFromProvider(String media, long id, String providerId) throws ApiException {
        if (id <= 0) return false;
        JsonNode peru = request(media + "/" + id + "/watch/providers", Map.of(), RESULT_TTL_MS)
                .path("results").path("PE");
        for (String category : List.of("flatrate", "free", "ads", "rent", "buy")) {
            JsonNode providers = peru.path(category);
            if (!providers.isArray()) continue;
            for (JsonNode provider : providers) {
                if (providerId.equals(text(provider, "provider_id"))) return true;
            }
        }
        return false;
    }

    private static boolean hasGenre(JsonNode genreIds, String selected) {
        if (!genreIds.isArray()) return false;
        for (JsonNode id : genreIds) if (selected.equals(id.asText())) return true;
        return false;
    }

    private static String[] parseGenreSelection(String selection) {
        if (selection == null || !selection.matches("(?:movie|tv):\\d{1,6}")) return new String[]{null, ""};
        int colon = selection.indexOf(':');
        return new String[]{selection.substring(0, colon), selection.substring(colon + 1)};
    }

    private TmdbTitleDTO toTitle(JsonNode node, String kind) throws ApiException {
        String title = text(node, kind.equals("movie") ? "title" : "name");
        String date = text(node, kind.equals("movie") ? "release_date" : "first_air_date");
        String year = date.length() >= 4 ? date.substring(0,4) : "";
        List<String> genres = new ArrayList<>();
        JsonNode genreNodes = node.path("genres");
        if (genreNodes.isArray()) for (JsonNode g : genreNodes) if (!text(g,"name").isBlank()) genres.add(text(g,"name"));
        return new TmdbTitleDTO(node.path("id").asLong(), kind, title, text(node,"overview"),
                imageUrl(text(node,"poster_path"),"poster_sizes"),
                imageUrl(text(node,"backdrop_path"),"backdrop_sizes"), year,
                node.path("vote_average").asDouble(0), node.path("popularity").asDouble(0), genres);
    }

    private static String normalizeFilter(String filter) {
        return Set.of("movie","tv","anime").contains(filter) ? filter : "all";
    }
    private static Map<String,String> params(String... pairs) {
        Map<String,String> map = new LinkedHashMap<>();
        for (int i=0;i+1<pairs.length;i+=2) map.put(pairs[i],pairs[i+1]);
        return map;
    }
    private static String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.path(field);
        return value == null || value.isMissingNode() || value.isNull() ? "" : value.asText("");
    }
    private record CacheEntry(JsonNode json, long expiresAt) { }
}
