package com.cymbalvault.sounds.infrastructure;

import com.cymbalvault.sounds.application.SoundLimits;
import com.cymbalvault.sounds.domain.Mastering;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param tool what comes before the name of the program, such as "docker, exec, -i, ..."
 */
@ConfigurationProperties("cymbal-vault.sounds")
record SoundProperties(
    @DefaultValue List<String> tool,
    @DefaultValue("120") int mostSeconds,
    @DefaultValue("100") int mostMegabytes,
    @DefaultValue("0.05") double leadSeconds,
    @DefaultValue("1") double tailSeconds,
    @DefaultValue("-1") double ceilingDb,
    @DefaultValue("6") double mostGainDb) {

  SoundLimits limits() {
    return new SoundLimits(
        mostSeconds,
        mostMegabytes,
        new Mastering.Settings(leadSeconds, tailSeconds, ceilingDb, mostGainDb));
  }
}
