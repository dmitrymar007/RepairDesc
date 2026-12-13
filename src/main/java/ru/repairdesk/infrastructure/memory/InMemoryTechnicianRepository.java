package ru.repairdesk.infrastructure.memory;

import org.springframework.stereotype.Repository;
import ru.repairdesk.application.TechnicianRepository;
import ru.repairdesk.domain.Technician;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class InMemoryTechnicianRepository implements TechnicianRepository {
    private final Map<Long, Technician> technicians = new ConcurrentHashMap<>();

    @Override
    public boolean existsById(long id) {
        return technicians.containsKey(id);
    }

    public void save(Technician technician) {
        technicians.put(technician.id(), technician);
    }
}
