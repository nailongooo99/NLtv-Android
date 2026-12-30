package com.rcst20.currentmusic.engine;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Pure-Java, bounded UPnP protocol helpers. Cleartext is restricted to the discovered LAN peer. */
final class CtDlnaProtocol {
    static final int MAX_BODY = 1024 * 1024;
    static final String SERVICE = "urn:schemas-upnp-org:service:AVTransport:";
    record Description(String name, URI control, String service) {}

    static boolean localIpv4(InetAddress address) {
        if (!(address instanceof Inet4Address)) return false;
        byte[] b = address.getAddress();
        int a = b[0] & 255, c = b[1] & 255;
        return a == 10 || (a == 172 && c >= 16 && c <= 31) ||
                (a == 192 && c == 168) || (a == 169 && c == 254);
    }

    static boolean sameSubnet(InetAddress a, InetAddress b, int prefix) {
        if (!(a instanceof Inet4Address) || !(b instanceof Inet4Address) || prefix < 1 || prefix > 32) return false;
        byte[] x = a.getAddress(), y = b.getAddress();
        for (int i = 0; i < prefix; i++) {
            int mask = 1 << (7 - i % 8);
            if ((x[i / 8] & mask) != (y[i / 8] & mask)) return false;
        }
        return true;
    }

    static URI peerUri(String text, InetAddress peer) {
        try {
            URI u = URI.create(text.trim());
            if (!localIpv4(peer) || !"http".equalsIgnoreCase(u.getScheme()) ||
                    !peer.getHostAddress().equals(u.getHost()) || u.getUserInfo() != null ||
                    u.getFragment() != null || u.getPort() == 0 || u.getPort() > 65535 ||
                    u.toASCIIString().length() > 2048) return null;
            return u;
        } catch (IllegalArgumentException e) { return null; }
    }

    static URI location(String response, InetAddress peer) {
        String[] lines = response.split("\\r?\\n");
        if (lines.length == 0 || !lines[0].matches("(?i)HTTP/1\\.[01] 200(?: .*)?")) return null;
        for (String line : lines) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase("location"))
                return peerUri(line.substring(colon + 1), peer);
        }
        return null;
    }

    static Description description(String xml, URI location, InetAddress peer) throws Exception {
        if (xml.length() > MAX_BODY || xml.toUpperCase(Locale.ROOT).contains("<!DOCTYPE") ||
                xml.toUpperCase(Locale.ROOT).contains("<!ENTITY")) throw new IOException("Unsafe XML");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setExpandEntityReferences(false);
        try { factory.setFeature("http://xml.org/sax/features/external-general-entities", false); } catch (Exception ignored) {}
        try { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false); } catch (Exception ignored) {}
        Document doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        NodeList devices = doc.getElementsByTagNameNS("*", "device");
        for (int i = 0; i < devices.getLength(); i++) {
            Element device = (Element) devices.item(i);
            if (!child(device, "deviceType").startsWith("urn:schemas-upnp-org:device:MediaRenderer:")) continue;
            Element list = childElement(device, "serviceList");
            if (list == null) continue;
            NodeList services = list.getElementsByTagNameNS("*", "service");
            for (int j = 0; j < services.getLength(); j++) {
                Element service = (Element) services.item(j);
                String type = child(service, "serviceType");
                if (!type.matches(SERVICE + "[1-9][0-9]*")) continue;
                String path = child(service, "controlURL");
                if (path.isBlank()) continue;
                URI base = location;
                NodeList bases = doc.getElementsByTagNameNS("*", "URLBase");
                if (bases.getLength() > 0) {
                    URI supplied = peerUri(bases.item(0).getTextContent().trim(), peer);
                    if (supplied != null) base = supplied;
                }
                URI control = peerUri(base.resolve(path).toASCIIString(), peer);
                if (control != null) {
                    String name = child(device, "friendlyName");
                    return new Description(name.isBlank() ? peer.getHostAddress() : name.substring(0, Math.min(name.length(), 120)), control, type);
                }
            }
        }
        throw new IOException("No AVTransport renderer");
    }

    private static Element childElement(Element parent, String name) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e && name.equals(e.getLocalName())) return e;
        return null;
    }
    private static String child(Element parent, String name) {
        Element e = childElement(parent, name);
        return e == null ? "" : e.getTextContent().trim();
    }
    static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
    static String soap(String service, String action, Map<String, String> args) {
        if (!service.matches(SERVICE + "[1-9][0-9]*") ||
                !Set.of("SetAVTransportURI", "Play", "Stop", "Seek").contains(action)) throw new IllegalArgumentException();
        StringBuilder body = new StringBuilder("<InstanceID>0</InstanceID>");
        args.forEach((k, v) -> {
            if (!Set.of("CurrentURI", "CurrentURIMetaData", "Speed", "Unit", "Target").contains(k))
                throw new IllegalArgumentException();
            body.append('<').append(k).append('>').append(escape(v)).append("</").append(k).append('>');
        });
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
                "<s:Body><u:" + action + " xmlns:u=\"" + service + "\">" + body + "</u:" + action + "></s:Body></s:Envelope>";
    }

    static String metadata(String uri, String title, String mime) {
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
                "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>" + escape(title) +
                "</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo=\"http-get:*:" +
                escape(mime) + ":*\">" + escape(uri) + "</res></item></DIDL-Lite>";
    }

    static String seekTime(long ms) {
        long seconds = Math.max(0, ms) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    /** Minimal HTTP/1.1 response parser (Content-Length, chunked and close-delimited). */
    static String readResponse(InputStream stream) throws IOException {
        BufferedInputStream in = new BufferedInputStream(stream);
        long end = System.nanoTime() + 8_000_000_000L;
        String status = line(in, end);
        if (!status.matches("HTTP/1\\.[01] 2[0-9]{2}(?: .*)?")) throw new IOException("电视返回非成功 HTTP 状态");
        Map<String, String> headers = new HashMap<>();
        for (int i = 0; ; i++) {
            if (i > 100) throw new IOException("Too many headers");
            String row = line(in, end);
            if (row.isEmpty()) break;
            int colon = row.indexOf(':');
            if (colon <= 0) throw new IOException("Invalid HTTP header");
            headers.put(row.substring(0, colon).toLowerCase(Locale.ROOT), row.substring(colon + 1).trim());
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (headers.getOrDefault("transfer-encoding", "").equalsIgnoreCase("chunked")) {
            while (true) {
                String size = line(in, end).split(";", 2)[0].trim();
                int count;
                try { count = Integer.parseInt(size, 16); } catch (Exception e) { throw new IOException("Invalid chunk"); }
                if (count == 0) break;
                copy(in, body, count, end);
                if (!line(in, end).isEmpty()) throw new IOException("Invalid chunk separator");
            }
        } else if (headers.containsKey("content-length")) {
            int count;
            try { count = Integer.parseInt(headers.get("content-length")); } catch (Exception e) { throw new IOException("Invalid length"); }
            copy(in, body, count, end);
        } else {
            byte[] buffer = new byte[4096];
            for (int count; (count = in.read(buffer)) != -1;) {
                if (System.nanoTime() > end || body.size() + count > MAX_BODY) throw new IOException("TV response too large or slow");
                body.write(buffer, 0, count);
            }
        }
        return body.toString(StandardCharsets.UTF_8.name());
    }
    private static String line(InputStream in, long end) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int b; (b = in.read()) != -1;) {
            if (System.nanoTime() > end || out.size() >= 8192) throw new IOException("TV header too large or slow");
            if (b == '\n') return out.toString(StandardCharsets.ISO_8859_1.name()).replaceFirst("\\r$", "");
            out.write(b);
        }
        throw new EOFException("Incomplete HTTP response");
    }
    private static void copy(InputStream in, ByteArrayOutputStream out, int count, long end) throws IOException {
        if (count < 0 || count > MAX_BODY - out.size()) throw new IOException("TV response too large");
        byte[] buffer = new byte[4096];
        while (count > 0) {
            if (System.nanoTime() > end) throw new IOException("TV response too slow");
            int n = in.read(buffer, 0, Math.min(buffer.length, count));
            if (n < 0) throw new EOFException("Incomplete TV response");
            out.write(buffer, 0, n);
            count -= n;
        }
    }
}
