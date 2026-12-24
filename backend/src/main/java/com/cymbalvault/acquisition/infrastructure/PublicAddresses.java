package com.cymbalvault.acquisition.infrastructure;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.apache.hc.client5.http.DnsResolver;

/**
 * Resolves only hosts on the public internet, so that a typed address can't make the server talk to
 * itself or to its private neighbours. The connection uses exactly the addresses checked here, also
 * after a redirect. Checking the name first and connecting later would leave a gap.
 */
final class PublicAddresses implements DnsResolver {

  /** The host is fine as a name, but leads somewhere private. */
  static final class PrivateAddressException extends UnknownHostException {
    PrivateAddressException(String host) {
      super(host);
    }
  }

  private final DnsResolver delegate;

  PublicAddresses(DnsResolver delegate) {
    this.delegate = delegate;
  }

  @Override
  public InetAddress[] resolve(String host) throws UnknownHostException {
    InetAddress[] addresses = delegate.resolve(host);
    for (InetAddress address : addresses) {
      if (!isPublic(address)) {
        throw new PrivateAddressException(host);
      }
    }
    return addresses;
  }

  @Override
  public String resolveCanonicalHostname(String host) throws UnknownHostException {
    return delegate.resolveCanonicalHostname(host);
  }

  static boolean isPublic(InetAddress address) {
    if (address.isAnyLocalAddress()
        || address.isLoopbackAddress()
        || address.isLinkLocalAddress()
        || address.isSiteLocalAddress()
        || address.isMulticastAddress()) {
      return false;
    }
    byte[] bytes = address.getAddress();
    int first = bytes[0] & 0xff;
    int second = bytes[1] & 0xff;
    int third = bytes[2] & 0xff;
    if (address instanceof Inet4Address) {
      boolean reserved =
          first == 0
              || first >= 240
              || (first == 100 && second >= 64 && second < 128) // shared by carriers
              || (first == 192 && second == 0 && (third == 0 || third == 2))
              || (first == 198 && (second == 18 || second == 19));
      return !reserved;
    }
    // Global unicast only. Tunnels that carry an IPv4 address inside are left out.
    boolean teredo = first == 0x20 && second == 0x01 && third == 0 && bytes[3] == 0;
    boolean sixToFour = first == 0x20 && second == 0x02;
    return (first & 0xe0) == 0x20 && !teredo && !sixToFour;
  }
}
