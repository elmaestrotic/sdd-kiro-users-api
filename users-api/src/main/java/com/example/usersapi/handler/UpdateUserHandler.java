package com.example.usersapi.handler;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.exception.ConflictException;
import com.example.usersapi.exception.ForbiddenException;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.exception.ValidationException;
import com.example.usersapi.model.UpdateUserRequest;
import com.example.usersapi.model.User;
import com.example.usersapi.repository.CognitoUserRepository;
import com.example.usersapi.repository.UserRepository;
import com.example.usersapi.service.UserService;
import com.example.usersapi.service.UserServiceImpl;
import com.example.usersapi.util.JsonMapper;
import com.example.usersapi.util.ClaimsParser;
import com.example.usersapi.util.ResponseBuilder;
import com.example.usersapi.validator.UserRequestValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;

import java.util.List;

public class UpdateUserHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {

    private static final Logger logger = LoggerFactory.getLogger(UpdateUserHandler.class);

    private final UserService userService;

    public UpdateUserHandler() {
        CognitoIdentityProviderClient cognitoClient = CognitoIdentityProviderClient.builder()
                .region(Region.of(System.getenv().getOrDefault("AWS_REGION", "us-east-1")))
                .build();
        UserRepository repository = new CognitoUserRepository(cognitoClient);
        this.userService = new UserServiceImpl(repository);
    }

    /** Constructor para pruebas unitarias: permite inyectar un UserService simulado. */
    UpdateUserHandler(UserService userService) {
        this.userService = userService;
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        String requestId = event.getRequestContext().getRequestId();

        try {
            String userId = event.getPathParameters().get("userId");
            UserRequestValidator.validateUserId(userId);

            String callerSub = ClaimsParser.callerSub(event);
            List<String> callerGroups = ClaimsParser.callerGroups(event);

            UpdateUserRequest request = JsonMapper.fromJson(event.getBody(), UpdateUserRequest.class);
            UserRequestValidator.validateUpdate(request);

            User user = userService.updateUser(userId, request, callerSub, callerGroups);
            return ResponseBuilder.ok(user, requestId);

        } catch (ValidationException e) {
            return ResponseBuilder.validationError(e.getDetails(), requestId);
        } catch (ForbiddenException e) {
            return ResponseBuilder.error(403, "Forbidden", e.getMessage(), requestId);
        } catch (NotFoundException e) {
            return ResponseBuilder.error(404, "Not Found", e.getMessage(), requestId);
        } catch (ConflictException e) {
            return ResponseBuilder.error(409, "Conflict", e.getMessage(), requestId);
        } catch (Exception e) {
            logger.error("Unexpected error handling updateUser request [requestId={}]", requestId, e);
            return ResponseBuilder.error(500, "Internal Server Error", "An unexpected error occurred.", requestId);
        }
    }
}
