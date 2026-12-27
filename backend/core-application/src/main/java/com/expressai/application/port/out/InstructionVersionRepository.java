package com.expressai.application.port.out;

import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Optional;

public interface InstructionVersionRepository {
  int KEEP = 50;

  void insert(InstructionVersion version);

  void replaceSource(BotId bot, String id, Source source);

  List<InstructionVersion> recent(BotId bot, int limit);

  Optional<InstructionVersion> find(BotId bot, String id);

  void trim(BotId bot, int keep);
}
