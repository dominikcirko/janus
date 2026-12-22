package janus.architecturefixtures.orders;

import janus.architecturefixtures.orders.dto.OrderResponse;
import janus.architecturefixtures.payments.Payment;

public record Order(OrderResponse response, Payment payment) {
}
