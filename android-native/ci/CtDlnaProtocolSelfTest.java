package com.rcst20.currentmusic.engine;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;

public class CtDlnaProtocolSelfTest {
    static int count;
    static void check(boolean result) { if (!result) throw new AssertionError("Assertion " + (count + 1)); count++; }
    interface Checked { void run() throws Exception; }
    static void rejects(Checked call) throws Exception {
        try { call.run(); } catch (Exception expected) { count++; return; }
        throw new AssertionError("Expected rejection");
    }
    static ByteArrayInputStream in(String value) { return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8)); }
    public static void main(String[] args) throws Exception {
        InetAddress peer = InetAddress.getByName("192.168.1.12");
        check(CtDlnaProtocol.localIpv4(peer));
        check(CtDlnaProtocol.localIpv4(InetAddress.getByName("172.31.0.2")));
        check(!CtDlnaProtocol.localIpv4(InetAddress.getByName("172.32.0.2")));
        check(!CtDlnaProtocol.localIpv4(InetAddress.getByName("127.0.0.1")));
        check(!CtDlnaProtocol.localIpv4(InetAddress.getByName("8.8.8.8")));
        check(CtDlnaProtocol.sameSubnet(peer, InetAddress.getByName("192.168.1.10"), 24));
        check(!CtDlnaProtocol.sameSubnet(peer, InetAddress.getByName("192.168.2.10"), 24));
        check(CtDlnaProtocol.sameSubnet(peer, InetAddress.getByName("192.168.1.15"), 29));
        check(!CtDlnaProtocol.sameSubnet(peer, InetAddress.getByName("192.168.1.16"), 29));
        URI loc = CtDlnaProtocol.location("HTTP/1.1 200 OK\r\nLoCaTiOn: http://192.168.1.12:8192/dmr.xml\r\n\r\n", peer);
        check(loc != null);
        check(CtDlnaProtocol.peerUri("http://192.168.1.13/desc", peer) == null);
        check(CtDlnaProtocol.peerUri("http://example.com/desc", peer) == null);
        check(CtDlnaProtocol.peerUri("http://u:p@192.168.1.12/desc", peer) == null);
        check(CtDlnaProtocol.peerUri("http://192.168.1.12/desc#x", peer) == null);
        check(CtDlnaProtocol.peerUri("http://192.168.1.12:99999/desc", peer) == null);
        check(CtDlnaProtocol.location("HTTP/1.1 302 Found\r\nLocation: " + loc + "\r\n", peer) == null);
        String xml = "<root xmlns='urn:schemas-upnp-org:device-1-0'><device><deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType><friendlyName>Test TV</friendlyName><serviceList><service><serviceType>urn:schemas-upnp-org:service:AVTransport:2</serviceType><controlURL>/control</controlURL></service></serviceList></device></root>";
        var d = CtDlnaProtocol.description(xml, loc, peer);
        check(d.name().equals("Test TV"));
        check(d.control().toString().equals("http://192.168.1.12:8192/control"));
        check(d.service().endsWith(":2"));
        rejects(() -> CtDlnaProtocol.description(xml.replace(">/control<", ">http://192.168.1.13/control<"), loc, peer));
        rejects(() -> CtDlnaProtocol.description("<!DOCTYPE x [<!ENTITY x SYSTEM 'file:///etc/passwd'>]>" + xml, loc, peer));
        rejects(() -> CtDlnaProtocol.description(xml.replace("MediaRenderer", "MediaServer"), loc, peer));
        String soap = CtDlnaProtocol.soap(d.service(), "SetAVTransportURI",
                Map.of("CurrentURI", "https://example.com/v?a=1&b=2", "CurrentURIMetaData", "<title>&"));
        check(soap.contains("a=1&amp;b=2"));
        check(soap.contains("&lt;title&gt;&amp;"));
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in(soap)); count++;
        String metadata = CtDlnaProtocol.metadata("https://example.com/a?b=1&c=2", "A < B", "video/mp4");
        check(metadata.contains("A &lt; B") && metadata.contains("b=1&amp;c=2")); 
        rejects(() -> CtDlnaProtocol.soap(d.service(), "Invalid", Map.of()));
        check(CtDlnaProtocol.seekTime(3_665_000L).equals("01:01:05"));
        check(CtDlnaProtocol.seekTime(-9).equals("00:00:00"));
        check(CtDlnaProtocol.readResponse(in("HTTP/1.1 200 OK\r\nContent-Length: 3\r\n\r\nabc")).equals("abc"));
        check(CtDlnaProtocol.readResponse(in("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n3\r\nabc\r\n2\r\nde\r\n0\r\n\r\n")).equals("abcde"));
        check(CtDlnaProtocol.readResponse(in("HTTP/1.0 200 OK\r\n\r\nabc")).equals("abc"));
        rejects(() -> CtDlnaProtocol.readResponse(in("HTTP/1.1 302 Found\r\n\r\n")));
        rejects(() -> CtDlnaProtocol.readResponse(in("HTTP/1.1 500 Error\r\n\r\n")));
        rejects(() -> CtDlnaProtocol.readResponse(in("HTTP/1.1 200 OK\r\nContent-Length: 1048577\r\n\r\n")));
        rejects(() -> CtDlnaProtocol.readResponse(in("HTTP/1.1 200 OK\r\nContent-Length: 8\r\n\r\nabc")));
        System.out.println("PASS: " + count + " DLNA protocol assertions");
    }
}
