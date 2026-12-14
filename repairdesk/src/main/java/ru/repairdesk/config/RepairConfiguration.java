package ru.repairdesk.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.repairdesk.application.TechnicianRepository;
import ru.repairdesk.application.TicketRepository;
import ru.repairdesk.application.TicketService;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SlaProperties.class)
public class RepairConfiguration {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    TicketService ticketService(TicketRepository tickets, TechnicianRepository technicians,
                                Clock clock, SlaProperties sla) {
        return new TicketService(tickets, technicians, clock, sla.normal(), sla.urgent());
    }
}
