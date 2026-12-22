package janus.architecturefixtures.payments;

import janus.architecturefixtures.orders.Order;

public record Payment(Order order) {
}
