package sd2526.trab.impl.replication;

import java.io.IOException;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

import sd2526.trab.api.rest.RestMessages;

@Provider
public class VersionHeaderHandler implements ContainerRequestFilter, ContainerResponseFilter {

    public static final ThreadLocal<Long> version = new ThreadLocal<>();

    //ler o header
    @Override
    public void filter(ContainerRequestContext request) throws IOException {
        String header = request.getHeaderString(RestMessages.HEADER_VERSION);
        if (header != null && !header.isEmpty())
            version.set(Long.parseLong(header));
        else
            version.remove();
    }

    //adicionar o header
    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) throws IOException {
        Long v = version.get();
        if (v != null)
            response.getHeaders().add(RestMessages.HEADER_VERSION, Long.toString(v));
        version.remove();
    }
}