package org.acme.vehiclerouting.bootstrap;

import javax.enterprise.context.ApplicationScoped;
import javax.enterprise.event.Observes;
import javax.inject.Inject;

import io.quarkus.runtime.StartupEvent;
import org.acme.vehiclerouting.domain.Location;
import org.acme.vehiclerouting.domain.VehicleRoutingSolution;
import org.acme.vehiclerouting.persistence.VehicleRoutingSolutionRepository;

@ApplicationScoped
public class DemoDataGenerator {

    private final VehicleRoutingSolutionRepository repository;
    private final DemoDataBuilder demoDataBuilder;

    @Inject
    public DemoDataGenerator(VehicleRoutingSolutionRepository repository, DemoDataBuilder demoDataBuilder) {
        this.repository = repository;
        this.demoDataBuilder = demoDataBuilder;
    }

    public void generateDemoData(@Observes StartupEvent startupEvent) {
        VehicleRoutingSolution problem = demoDataBuilder
                .setMinDemand(1)
                .setMaxDemand(2)
                .setVehicleCapacity(25)
                .setCustomerCount(77)
                .setVehicleCount(6)
                .setDepotCount(2)
                .setSouthWestCorner(new Location(0L, 32.0, -9.0))
                .setNorthEastCorner(new Location(0L, 33.6, -6.0))
                .build();

        repository.update(problem);
    }
}