package backend.urlvalidation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IpAddressPolicyTest {

    private static boolean blocked(String ip) throws Exception {
        return IpAddressPolicy.isBlocked(InetAddress.getByName(ip));
    }

    @Test
    void nat64WithPublicIpv4IsAllowed() throws Exception {
        assertFalse(blocked("64:ff9b::808:808"));       // 8.8.8.8
        assertFalse(blocked("64:ff9b::d8c6:4f43"));     // 216.198.79.67
        assertFalse(blocked("64:ff9b::401d:1143"));     // 64.29.17.67
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "64:ff9b::7f00:1",       // 127.0.0.1 hidden in NAT64
            "64:ff9b::a9fe:a9fe",    // 169.254.169.254 cloud metadata
            "64:ff9b::c0a8:101",     // 192.168.1.1
            "64:ff9b::a00:5",        // 10.0.0.5
            "64:ff9b:1::1"           // local-use NAT64 prefix, never allowed
    })
    void nat64HidingInternalAddressesIsBlocked(String ip) throws Exception {
        assertTrue(blocked(ip), ip + " should be blocked");
    }
}