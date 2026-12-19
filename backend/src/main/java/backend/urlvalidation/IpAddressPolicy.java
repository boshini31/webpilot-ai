package backend.urlvalidation;
import java.net.InetAddress;

/**
 * Decides whether an IP address is a restricted destination.
 * Rule: if in doubt, block.
 */
public final class IpAddressPolicy {

    private IpAddressPolicy() {
    }

    public static boolean isBlocked(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        return b.length == 4 ? isBlockedIpv4(b) : isBlockedIpv6(b);
    }

    private static boolean isBlockedIpv4(byte[] b) {
        int a = b[0] & 0xFF;
        int c = b[1] & 0xFF;
        int d = b[2] & 0xFF;

        return a == 0                                   // 0.0.0.0/8 "this network"
                || a == 10                              // 10.0.0.0/8 private
                || (a == 100 && c >= 64 && c <= 127)   // 100.64.0.0/10 carrier-grade NAT
                || a == 127                             // loopback
                || (a == 169 && c == 254)               // link-local + cloud metadata
                || (a == 172 && c >= 16 && c <= 31)     // 172.16.0.0/12 private
                || (a == 192 && c == 0 && d == 0)       // 192.0.0.0/24 protocol assignments
                || (a == 192 && c == 0 && d == 2)       // documentation range
                || (a == 192 && c == 168)               // 192.168.0.0/16 private
                || (a == 198 && (c == 18 || c == 19))   // 198.18.0.0/15 benchmarking
                || (a == 198 && c == 51 && d == 100)    // documentation range
                || (a == 203 && c == 0 && d == 113)     // documentation range
                || a >= 224;                            // multicast + reserved
    }

      private static boolean isBlockedIpv6(byte[] b) {
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;

        // IPv4-mapped (::ffff:a.b.c.d): check the embedded IPv4 address
        boolean mapped = true;
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) {
                mapped = false;
                break;
            }
        }
        if (mapped && (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF) {
            return isBlockedIpv4(new byte[] { b[12], b[13], b[14], b[15] });
        }

        // NAT64 well-known prefix 64:ff9b::/96: the real server is the embedded IPv4 address,
        // so it gets exactly the same checks as a plain IPv4 address.
        if (isNat64Prefix96(b)) {
            return isBlockedIpv4(new byte[] { b[12], b[13], b[14], b[15] });
        }

        return (first & 0xFE) == 0xFC                       // fc00::/7 unique local
                || (first == 0xFE && (second & 0xC0) == 0x80) // fe80::/10 link-local
                || (first == 0x20 && second == 0x01 && b[2] == 0x0D && (b[3] & 0xFF) == 0xB8) // 2001:db8::/32 documentation
                // any other 64:ff9b::/32 address (for example the local-use 64:ff9b:1::/48) stays blocked
                || (first == 0x00 && second == 0x64 && (b[2] & 0xFF) == 0xFF && (b[3] & 0xFF) == 0x9B);
    }

     /** True only for exactly 64:ff9b::/96 (bytes 4 to 11 are zero). */
    private static boolean isNat64Prefix96(byte[] b) {
        if (b[0] != 0x00 || b[1] != 0x64 || (b[2] & 0xFF) != 0xFF || (b[3] & 0xFF) != 0x9B) {
            return false;
        }
        for (int i = 4; i < 12; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return true;
    }
}