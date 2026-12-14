package ru.repairdesk.storage;

import org.springframework.stereotype.Repository;
import ru.repairdesk.application.TechnicianRepository;

import java.util.Set;

@Repository
public class InMemoryTechnicianRepository implements TechnicianRepository {
    private final Set<Long> technicianIds = Set.of(1L, 2L);

    @Override
    public boolean exists(long id) {
        return technicianIds.contains(id);
    }
}
