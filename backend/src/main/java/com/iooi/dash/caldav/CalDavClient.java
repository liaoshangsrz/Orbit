package com.iooi.dash.caldav;

import com.iooi.dash.error.CalDavException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CalDavClient {

    private static final String USER_AGENT = "BamDash/1.0";

    public record RemoteCalendar(String href, String name, String color, String kind) {
    }

    public record RemoteResource(String href, String etag, String ics) {
    }

    public record Change(String href, String etag) {
    }

    public record SyncResult(List<Change> changes, List<String> deleted, String token) {
    }

    public record Discovery(String baseUrl, String principalUrl, String homeUrl, List<RemoteCalendar> calendars) {
    }

    public record PutResult(int status, String etag) {
    }

    public record CalState(String ctag, String syncToken) {
    }

    private record Resp(int status, String body, String etag, String url) {
    }

    private final HttpClient http;
    private final String authHeader;
    private String baseUrl;

    public CalDavClient(String appleId, String password, String initialBase) {
        this.authHeader = "Basic " + Base64.getEncoder()
                .encodeToString((appleId + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.baseUrl = normalizeBase(initialBase);
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public String baseUrl() {
        return baseUrl;
    }

    public Discovery discover() throws Exception {
        Resp r1 = propfind(baseUrl, PF_PRINCIPAL, "0");
        checkAuth(r1);
        if (r1.status != 207) {
            throw new CalDavException(r1.status, "连接 iCloud 日历失败 (" + r1.status + ")");
        }
        String principalHref = hrefOfProp(r1.body, "current-user-principal");
        if (principalHref == null) {
            throw new CalDavException(0, "iCloud 返回了无法识别的日历响应");
        }
        String principalUrl = abs(principalHref);

        Resp r2 = propfind(principalUrl, PF_HOME, "0");
        checkAuth(r2);
        if (r2.status != 207) {
            throw new CalDavException(r2.status, "读取 iCloud 日历信息失败 (" + r2.status + ")");
        }
        String homeHref = hrefOfProp(r2.body, "calendar-home-set");
        if (homeHref == null) {
            throw new CalDavException(0, "读取 iCloud 日历目录失败");
        }
        String homeUrl = abs(homeHref);

        Resp r3 = propfind(homeUrl, PF_CALENDARS, "1");
        checkAuth(r3);
        if (r3.status != 207) {
            throw new CalDavException(r3.status, "读取 iCloud 日历列表失败 (" + r3.status + ")");
        }
        Document doc = Xml.parse(r3.body);
        List<RemoteCalendar> calendars = new ArrayList<>();
        for (Element resp : Xml.children(doc.getDocumentElement(), "response")) {
            Element rt = Xml.firstDescendant(resp, "resourcetype");
            if (rt == null || Xml.firstDescendant(rt, "calendar") == null) {
                continue;
            }
            String href = Xml.directText(resp, "href");
            if (href == null || href.isBlank()) {
                continue;
            }
            Element compSet = Xml.firstDescendant(resp, "supported-calendar-component-set");
            String kind = "event";
            if (compSet != null) {
                boolean hasEvent = false;
                boolean hasTodo = false;
                for (Element comp : Xml.children(compSet, "comp")) {
                    String cn = comp.getAttribute("name");
                    if ("VEVENT".equalsIgnoreCase(cn)) {
                        hasEvent = true;
                    } else if ("VTODO".equalsIgnoreCase(cn)) {
                        hasTodo = true;
                    }
                }
                if (hasTodo) {
                    kind = "todo";
                } else if (hasEvent) {
                    kind = "event";
                } else {
                    continue;
                }
            }
            String name = Xml.text(Xml.firstDescendant(resp, "displayname"));
            String color = normalizeColor(Xml.text(Xml.firstDescendant(resp, "calendar-color")));
            calendars.add(new RemoteCalendar(abs(href), name == null || name.isBlank() ? "日历" : name.trim(),
                    color, kind));
        }
        return new Discovery(baseUrl, principalUrl, homeUrl, calendars);
    }

    public List<RemoteResource> calendarQueryAll(String calUrl) throws Exception {
        return calendarQueryAll(calUrl, "VEVENT");
    }

    public List<RemoteResource> calendarQueryAll(String calUrl, String component) throws Exception {
        String comp = "VTODO".equalsIgnoreCase(component) ? "VTODO" : "VEVENT";
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<C:calendar-query xmlns:D=\"DAV:\" xmlns:C=\"urn:ietf:params:xml:ns:caldav\">" +
                "<D:prop><D:getetag/><C:calendar-data/></D:prop>" +
                "<C:filter><C:comp-filter name=\"VCALENDAR\">" +
                "<C:comp-filter name=\"" + comp + "\"/>" +
                "</C:comp-filter></C:filter>" +
                "</C:calendar-query>";
        Resp r = exec("REPORT", calUrl, body, headers("1", "application/xml; charset=utf-8"));
        checkAuth(r);
        if (r.status != 207) {
            throw new CalDavException(r.status, "拉取日历失败 (" + r.status + ")");
        }
        return parseResources(Xml.parse(r.body));
    }

    public SyncResult sync(String calUrl, String token) throws Exception {
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<D:sync-collection xmlns:D=\"DAV:\">" +
                "<D:sync-token>" + escapeXml(token) + "</D:sync-token>" +
                "<D:sync-level>1</D:sync-level>" +
                "<D:prop><D:getetag/></D:prop>" +
                "</D:sync-collection>";
        Resp r = exec("REPORT", calUrl, body, headers("1", "application/xml; charset=utf-8"));
        if (r.status == 401) {
            throw new CalDavException(401, "Apple ID 或 App 专用密码不正确");
        }
        if (r.status != 207) {
            throw new CalDavException(r.status, "增量同步失败 (" + r.status + ")");
        }
        Document doc = Xml.parse(r.body);
        Element root = doc.getDocumentElement();
        String newToken = null;
        Element tokenEl = Xml.firstChild(root, "sync-token");
        if (tokenEl == null) {
            tokenEl = Xml.firstDescendant(root, "sync-token");
        }
        if (tokenEl != null && tokenEl.getTextContent() != null && !tokenEl.getTextContent().isBlank()) {
            newToken = tokenEl.getTextContent().trim();
        }
        List<Change> changes = new ArrayList<>();
        List<String> deleted = new ArrayList<>();
        for (Element resp : Xml.children(root, "response")) {
            String href = Xml.directText(resp, "href");
            if (href == null || href.isBlank()) {
                continue;
            }
            String full = abs(href);
            Element statusEl = Xml.firstChild(resp, "status");
            if (statusEl != null) {
                String st = statusEl.getTextContent();
                if (st != null && st.contains("404")) {
                    deleted.add(full);
                }
                continue;
            }
            Element prop = Xml.firstDescendant(resp, "prop");
            String etag = prop == null ? null : Xml.text(Xml.firstDescendant(prop, "getetag"));
            if (etag == null) {
                continue;
            }
            changes.add(new Change(full, etag.trim()));
        }
        return new SyncResult(changes, deleted, newToken);
    }

    public List<RemoteResource> multiget(String calUrl, List<String> hrefs) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
                .append("<C:calendar-multiget xmlns:D=\"DAV:\" xmlns:C=\"urn:ietf:params:xml:ns:caldav\">")
                .append("<D:prop><D:getetag/><C:calendar-data/></D:prop>");
        for (String href : hrefs) {
            sb.append("<D:href>").append(escapeXml(pathOf(href))).append("</D:href>");
        }
        sb.append("</C:calendar-multiget>");
        Resp r = exec("REPORT", calUrl, sb.toString(), headers("1", "application/xml; charset=utf-8"));
        checkAuth(r);
        if (r.status != 207) {
            throw new CalDavException(r.status, "拉取日程失败 (" + r.status + ")");
        }
        return parseResources(Xml.parse(r.body));
    }

    public CalState getState(String calUrl) throws Exception {
        String body = "<D:propfind xmlns:D=\"DAV:\" xmlns:CS=\"http://calendarserver.org/ns/\">" +
                "<D:prop><CS:getctag/><D:sync-token/></D:prop></D:propfind>";
        Resp r = propfind(calUrl, body, "0");
        checkAuth(r);
        if (r.status != 207) {
            throw new CalDavException(r.status, "读取日历状态失败 (" + r.status + ")");
        }
        Document doc = Xml.parse(r.body);
        Element prop = Xml.firstDescendant(doc.getDocumentElement(), "prop");
        String ctag = prop == null ? null : Xml.text(Xml.firstDescendant(prop, "getctag"));
        String token = prop == null ? null : Xml.text(Xml.firstDescendant(prop, "sync-token"));
        return new CalState(ctag == null ? null : ctag.trim(),
                token == null || token.isBlank() ? null : token.trim());
    }

    public String getEtag(String url) throws Exception {
        String body = "<D:propfind xmlns:D=\"DAV:\"><D:prop><D:getetag/></D:prop></D:propfind>";
        Resp r = propfind(url, body, "0");
        checkAuth(r);
        if (r.status != 207) {
            return null;
        }
        Document doc = Xml.parse(r.body);
        Element e = Xml.firstDescendant(doc.getDocumentElement(), "getetag");
        return e == null ? null : e.getTextContent().trim();
    }

    public PutResult put(String url, String ics, String ifMatch, String ifNoneMatch) throws Exception {
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "text/calendar; charset=utf-8");
        if (ifMatch != null) {
            h.put("If-Match", ifMatch);
        }
        if (ifNoneMatch != null) {
            h.put("If-None-Match", ifNoneMatch);
        }
        Resp r = exec("PUT", url, ics, h);
        checkAuth(r);
        if (r.status == 412 || r.status == 404) {
            return new PutResult(r.status, r.etag);
        }
        if (r.status < 200 || r.status >= 300) {
            throw new CalDavException(r.status, "写入 iCloud 失败 (" + r.status + ")");
        }
        return new PutResult(r.status, r.etag);
    }

    public int delete(String url, String ifMatch) throws Exception {
        Map<String, String> h = new HashMap<>();
        if (ifMatch != null) {
            h.put("If-Match", ifMatch);
        }
        Resp r = exec("DELETE", url, null, h);
        checkAuth(r);
        if (r.status == 412 || r.status == 404) {
            return r.status;
        }
        if (r.status < 200 || r.status >= 300) {
            throw new CalDavException(r.status, "删除日程失败 (" + r.status + ")");
        }
        return r.status;
    }

    public void mkcalendar(String url, String displayName, String colorHex) throws Exception {
        mkcalendar(url, displayName, colorHex, null);
    }

    public void mkcalendar(String url, String displayName, String colorHex, String component) throws Exception {
        String comp = "VTODO".equalsIgnoreCase(component)
                ? "<C:supported-calendar-component-set><C:comp name=\"VTODO\"/></C:supported-calendar-component-set>"
                : "";
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<C:mkcalendar xmlns:D=\"DAV:\" xmlns:C=\"urn:ietf:params:xml:ns:caldav\" " +
                "xmlns:A=\"http://apple.com/ns/ical/\">" +
                "<D:set><D:prop>" +
                "<D:displayname>" + escapeXml(displayName) + "</D:displayname>" +
                "<A:calendar-color>" + escapeXml(colorHex) + "FF</A:calendar-color>" +
                comp +
                "</D:prop></D:set></C:mkcalendar>";
        Resp r = exec("MKCALENDAR", url, body, headers("0", "application/xml; charset=utf-8"));
        checkAuth(r);
        if (r.status < 200 || r.status >= 300) {
            throw new CalDavException(r.status, "创建日历失败 (" + r.status + ")");
        }
    }

    public void proppatch(String url, String displayName, String colorHex) throws Exception {
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<D:propertyupdate xmlns:D=\"DAV:\" xmlns:A=\"http://apple.com/ns/ical/\">" +
                "<D:set><D:prop>" +
                (displayName != null ? "<D:displayname>" + escapeXml(displayName) + "</D:displayname>" : "") +
                (colorHex != null ? "<A:calendar-color>" + escapeXml(colorHex) + "FF</A:calendar-color>" : "") +
                "</D:prop></D:set></D:propertyupdate>";
        Resp r = exec("PROPPATCH", url, body, headers("0", "application/xml; charset=utf-8"));
        checkAuth(r);
        if (r.status < 200 || r.status >= 300) {
            throw new CalDavException(r.status, "修改列表失败 (" + r.status + ")");
        }
    }

    public int deleteCollection(String url) throws Exception {
        Resp r = exec("DELETE", url, null, headers("0", "application/xml; charset=utf-8"));
        checkAuth(r);
        if (r.status == 404) {
            return 404;
        }
        if (r.status < 200 || r.status >= 300) {
            throw new CalDavException(r.status, "删除日历失败 (" + r.status + ")");
        }
        return r.status;
    }

    public String abs(String href) {
        String h = href.trim();
        if (h.startsWith("http://") || h.startsWith("https://")) {
            return h;
        }
        try {
            return URI.create(baseUrl).resolve(h).toString();
        } catch (Exception e) {
            return baseUrl.replaceAll("/+$", "") + "/" + h.replaceAll("^/+", "");
        }
    }

    private String pathOf(String href) {
        if (href.startsWith("http://") || href.startsWith("https://")) {
            try {
                URI u = URI.create(href);
                String p = u.getRawPath();
                return u.getRawQuery() == null ? p : p + "?" + u.getRawQuery();
            } catch (Exception e) {
                return href;
            }
        }
        return href;
    }

    private Resp propfind(String url, String body, String depth) throws Exception {
        return exec("PROPFIND", url, body, headers(depth, "application/xml; charset=utf-8"));
    }

    private Map<String, String> headers(String depth, String contentType) {
        Map<String, String> h = new HashMap<>();
        h.put("Depth", depth);
        h.put("Content-Type", contentType);
        return h;
    }

    private Resp exec(String method, String url, String body, Map<String, String> headers) throws Exception {
        String cur = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(cur)).timeout(Duration.ofSeconds(60));
            HttpRequest.BodyPublisher pub = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8);
            b.method(method, pub);
            b.header("Authorization", authHeader);
            b.header("User-Agent", USER_AGENT);
            for (Map.Entry<String, String> e : headers.entrySet()) {
                b.header(e.getKey(), e.getValue());
            }
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int sc = r.statusCode();
            if (sc == 301 || sc == 302 || sc == 307 || sc == 308) {
                String loc = r.headers().firstValue("location").orElse(null);
                if (loc != null && !loc.isBlank()) {
                    URI next = URI.create(cur).resolve(loc);
                    cur = next.toString();
                    String newBase = next.getScheme() + "://" + next.getRawAuthority() + "/";
                    if (!newBase.equals(baseUrl)) {
                        baseUrl = newBase;
                    }
                    continue;
                }
            }
            String etag = r.headers().firstValue("etag").orElse(null);
            return new Resp(sc, r.body(), etag, cur);
        }
        throw new CalDavException(0, "iCloud 重定向次数过多");
    }

    private void checkAuth(Resp r) {
        if (r.status == 401) {
            throw new CalDavException(401, "Apple ID 或 App 专用密码不正确");
        }
        if (r.status == 403) {
            throw new CalDavException(403, "iCloud 拒绝访问，请确认已开启双重认证并使用 App 专用密码");
        }
    }

    private String hrefOfProp(String xml, String propName) throws Exception {
        Document doc = Xml.parse(xml);
        Element holder = Xml.firstDescendant(doc.getDocumentElement(), propName);
        if (holder == null) {
            return null;
        }
        Element href = Xml.firstDescendant(holder, "href");
        return href == null ? null : href.getTextContent().trim();
    }

    private List<RemoteResource> parseResources(Document doc) {
        List<RemoteResource> out = new ArrayList<>();
        for (Element resp : Xml.children(doc.getDocumentElement(), "response")) {
            String href = Xml.directText(resp, "href");
            if (href == null || href.isBlank()) {
                continue;
            }
            Element prop = Xml.firstDescendant(resp, "prop");
            if (prop == null) {
                continue;
            }
            String ics = Xml.text(Xml.firstDescendant(prop, "calendar-data"));
            if (ics == null || ics.isBlank()) {
                continue;
            }
            String etag = Xml.text(Xml.firstDescendant(prop, "getetag"));
            out.add(new RemoteResource(abs(href), etag == null ? null : etag.trim(), ics));
        }
        return out;
    }

    private static String normalizeBase(String url) {
        String u = url == null || url.isBlank() ? "https://caldav.icloud.com/" : url.trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://" + u;
        }
        return u.endsWith("/") ? u : u + "/";
    }

    private static String normalizeColor(String raw) {
        if (raw == null) {
            return "#3B6EF5";
        }
        String s = raw.trim();
        if (s.matches("#[0-9a-fA-F]{8}")) {
            return s.substring(0, 7).toUpperCase();
        }
        if (s.matches("#[0-9a-fA-F]{6}")) {
            return s.toUpperCase();
        }
        return switch (s.toLowerCase()) {
            case "red" -> "#FF3B30";
            case "orange" -> "#FF9500";
            case "yellow" -> "#FFCC00";
            case "green" -> "#34C759";
            case "blue" -> "#007AFF";
            case "purple" -> "#AF52DE";
            case "brown" -> "#A2845E";
            default -> "#3B6EF5";
        };
    }

    private static String escapeXml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static final String PF_PRINCIPAL =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                    "<D:propfind xmlns:D=\"DAV:\"><D:prop><D:current-user-principal/></D:prop></D:propfind>";

    private static final String PF_HOME =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                    "<D:propfind xmlns:D=\"DAV:\" xmlns:C=\"urn:ietf:params:xml:ns:caldav\">" +
                    "<D:prop><C:calendar-home-set/></D:prop></D:propfind>";

    private static final String PF_CALENDARS =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                    "<D:propfind xmlns:D=\"DAV:\" xmlns:C=\"urn:ietf:params:xml:ns:caldav\" " +
                    "xmlns:A=\"http://apple.com/ns/ical/\" xmlns:CS=\"http://calendarserver.org/ns/\">" +
                    "<D:prop><D:displayname/><D:resourcetype/><C:supported-calendar-component-set/><A:calendar-color/><CS:getctag/><D:sync-token/></D:prop>" +
                    "</D:propfind>";
}