package ru.repairdesk.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.Status;

@Component
class DemoData implements CommandLineRunner {
    private final TicketService tickets;

    DemoData(TicketService tickets) {
        this.tickets = tickets;
    }

    @Override
    public void run(String... args) {
        tickets.create("Ноутбук Lenovo", "Не заряжается", Priority.NORMAL);

        var phone = tickets.create("Телефон Samsung", "Разбит экран", Priority.URGENT);
        tickets.changeStatus(phone.id(), Status.IN_PROGRESS, 1L, null);

        var printer = tickets.create("Принтер Canon", "Заминает бумагу", Priority.NORMAL);
        tickets.changeStatus(printer.id(), Status.IN_PROGRESS, 2L, null);
        tickets.changeStatus(printer.id(), Status.READY, null, "Заменён ролик подачи бумаги");
    }
}
