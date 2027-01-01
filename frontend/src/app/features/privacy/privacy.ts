import { httpResource } from '@angular/common/http';
import { Injectable, computed } from '@angular/core';

/** Who answers for the data of clients. All null until the owner has set every part. */
export interface ShopPrivacy {
  name: string | null;
  address: string | null;
  email: string | null;
}

export interface Responsible {
  name: string;
  address: string;
  email: string;
}

/** Asked for once. Without an answer the links to the notice stay away. */
@Injectable({ providedIn: 'root' })
export class Privacy {
  private readonly answer = httpResource<ShopPrivacy>(() => '/api/showroom/privacy');

  readonly loading = this.answer.isLoading;
  readonly responsible = computed<Responsible | null>(() => {
    const known = this.answer.hasValue() ? this.answer.value() : null;
    return known?.name && known.address && known.email
      ? { name: known.name, address: known.address, email: known.email }
      : null;
  });
}
