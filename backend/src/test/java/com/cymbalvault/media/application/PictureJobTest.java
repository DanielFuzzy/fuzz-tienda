package com.cymbalvault.media.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cymbalvault.media.application.PictureOptimizer.Facts;
import com.cymbalvault.media.application.PictureOptimizer.Rendition;
import com.cymbalvault.media.domain.FileFormat;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.shared.application.DomainEventPublisher;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class PictureJobTest {

  private final MediaAssetRepository assets = mock(MediaAssetRepository.class);
  private final PictureOptimizer optimizer = mock(PictureOptimizer.class);
  private final CodeReader codes = mock(CodeReader.class);
  private final PictureJob job =
      new PictureJob(
          assets,
          mock(MediaStore.class),
          optimizer,
          codes,
          mock(DomainEventPublisher.class),
          mock(PlatformTransactionManager.class),
          Clock.systemUTC());

  @Test
  void aFailedSearchForCodesDoesNotSpoilThePicture() {
    MediaAsset photo = prepared();
    when(codes.read(any())).thenThrow(new IllegalStateException("Broken"));
    job.handle(photo.id());
    assertThat(photo.status()).isEqualTo(MediaStatus.READY);
    assertThat(photo.codes()).isNull();
  }

  @Test
  void theCodesAreKeptWithThePicture() {
    MediaAsset photo = prepared();
    when(codes.read(any())).thenReturn(List.of(" FT-1 "));
    job.handle(photo.id());
    assertThat(photo.codes()).containsExactly(" FT-1 ");
  }

  private MediaAsset prepared() {
    MediaAsset photo =
        MediaAsset.receiveForIntake(
            UUID.randomUUID(),
            UUID.randomUUID(),
            MediaKind.PHOTO,
            "back.jpg",
            FileFormat.JPEG,
            10,
            Instant.now());
    when(assets.findById(photo.id())).thenReturn(Optional.of(photo));
    when(optimizer.inspect(any())).thenReturn(new Facts(null, null));
    when(optimizer.render(any(), anyBoolean(), any())).thenReturn(new Rendition(new byte[1], 1, 1));
    when(optimizer.losslessCopy(any(), anyBoolean(), anyInt())).thenReturn(new byte[1]);
    return photo;
  }
}
