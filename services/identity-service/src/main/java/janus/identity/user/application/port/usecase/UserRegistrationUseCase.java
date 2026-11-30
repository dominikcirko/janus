package janus.identity.user.application.port.usecase;

import janus.identity.user.application.port.usecase.model.UserCreateInput;
import janus.identity.user.application.port.usecase.model.UserOutput;

public interface UserRegistrationUseCase {

    UserOutput registerUser(UserCreateInput input);
}
