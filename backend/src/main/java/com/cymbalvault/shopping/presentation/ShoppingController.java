package com.cymbalvault.shopping.presentation;

import com.cymbalvault.access.api.SignedInAccounts;
import com.cymbalvault.shopping.application.ShoppingService;
import com.cymbalvault.shopping.domain.ShopEntry;
import com.cymbalvault.shopping.domain.ShopList;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * A person's own favorites and cart, for clients and admins alike. Below /api/me, so every account
 * may use it and nobody sees anybody else's.
 */
@RestController
class ShoppingController {

  private final ShoppingService shopping;
  private final SignedInAccounts accounts;

  ShoppingController(ShoppingService shopping, SignedInAccounts accounts) {
    this.shopping = shopping;
    this.accounts = accounts;
  }

  @GetMapping("/api/me/favorites")
  List<ShopEntry> favorites(Principal me) {
    return shopping.list(account(me), ShopList.FAVORITES);
  }

  @PutMapping("/api/me/favorites/{cymbalId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void favor(@PathVariable UUID cymbalId, Principal me) {
    shopping.add(account(me), ShopList.FAVORITES, cymbalId);
  }

  @DeleteMapping("/api/me/favorites/{cymbalId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void unfavor(@PathVariable UUID cymbalId, Principal me) {
    shopping.remove(account(me), ShopList.FAVORITES, cymbalId);
  }

  @GetMapping("/api/me/cart")
  List<ShopEntry> cart(Principal me) {
    return shopping.list(account(me), ShopList.CART);
  }

  @PutMapping("/api/me/cart/{cymbalId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void putInCart(@PathVariable UUID cymbalId, Principal me) {
    shopping.add(account(me), ShopList.CART, cymbalId);
  }

  @DeleteMapping("/api/me/cart/{cymbalId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void takeOutOfCart(@PathVariable UUID cymbalId, Principal me) {
    shopping.remove(account(me), ShopList.CART, cymbalId);
  }

  private UUID account(Principal me) {
    return accounts
        .idOf(me)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
  }
}
