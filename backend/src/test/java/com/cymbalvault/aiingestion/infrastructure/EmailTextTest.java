package com.cymbalvault.aiingestion.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailTextTest {

  @Test
  void keepsWhatAReaderSees() {
    String html =
        """
        <html><head><title>No</title><style>p { color: red }</style></head><body>
        <div style="display: none">Hidden preview\u200c</div>
        <table><tr><td>Item price</td><td>US&nbsp;$310.00</td></tr>
        <tr><td>Shipping</td><td>$18.50</td></tr></table>
        <p>Sold by <b>drum</b>shop<br>Thanks</p><img src="https://x.test/open.gif">
        </body></html>
        """;
    assertThat(EmailText.of(html, "Open this in a browser"))
        .isEqualTo("Item price US $310.00\nShipping $18.50\nSold by drumshop\nThanks");
  }

  @Test
  void usesThePlainTextWhenThereIsNoOther() {
    String tracking = "https://shop.test/" + "x".repeat(200);
    assertThat(EmailText.of(null, "Total:\u0000 5 EUR \r\n\r\n" + tracking + "\nhttps://a.test/1"))
        .isEqualTo("Total: 5 EUR\nhttps://a.test/1");
    assertThat(EmailText.of(" ", null)).isEmpty();
  }
}
