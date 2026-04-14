package org.acme.vehiclerouting.rest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.ws.rs.Consumes;
import javax.ws.rs.POST;
import javax.ws.rs.PathParam;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import org.acme.vehiclerouting.bootstrap.DemoDataBuilder;
import org.acme.vehiclerouting.bootstrap.ExcelProblemBuilder;
import org.acme.vehiclerouting.domain.Location;
import org.acme.vehiclerouting.domain.VehicleRoutingSolution;
import org.acme.vehiclerouting.persistence.VehicleRoutingSolutionRepository;
import org.jboss.resteasy.annotations.providers.multipart.MultipartForm;

@ApplicationScoped
@Path("/vrp")
@Produces(MediaType.APPLICATION_JSON)
public class ProblemImportResource {

    private final VehicleRoutingSolutionRepository repository;
    private final DemoDataBuilder demoDataBuilder;
    private final ExcelProblemBuilder excelProblemBuilder;

    @Inject
    public ProblemImportResource(
            VehicleRoutingSolutionRepository repository,
            DemoDataBuilder demoDataBuilder,
            ExcelProblemBuilder excelProblemBuilder) {
        this.repository = repository;
        this.demoDataBuilder = demoDataBuilder;
        this.excelProblemBuilder = excelProblemBuilder;
    }

    @POST
    @Path("/load-random")
    public Response loadRandom() {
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
        return Response.ok(problem).build();
    }

    @POST
    @Path("/load-excel")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Response loadExcel(@MultipartForm ExcelUploadForm form) {
        if (form == null || form.file == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("No Excel file was provided.")
                    .build();
        }

        java.nio.file.Path tempFile = null;

        try {
            String submittedFileName = form.fileName == null || form.fileName.trim().isEmpty()
                    ? "uploaded.xlsx"
                    : form.fileName.trim();

            String suffix = submittedFileName.toLowerCase().endsWith(".xlsx") ? ".xlsx" : ".tmp";
            tempFile = Files.createTempFile("vrp-upload-", suffix);

            try (InputStream inputStream = form.file) {
                Files.copy(inputStream, tempFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            VehicleRoutingSolution problem = excelProblemBuilder.buildFromExcel(tempFile.toString());
            repository.update(problem);

            return Response.ok(problem).build();
        } catch (IOException e) {
            return Response.serverError()
                    .entity("Failed to import Excel file: " + e.getMessage())
                    .build();
        } catch (RuntimeException e) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(e.getMessage())
                    .build();
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }
}