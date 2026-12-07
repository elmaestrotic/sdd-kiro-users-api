package com.example.usersapi.handler;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.example.usersapi.exception.NotFoundException;
import com.example.usersapi.exception.ValidationException;
import com.example.usersapi.model.User;
import com.example.usersapi.repository.CognitoUserRepository;
import com.example.usersapi.service.UserService;
import com.example.usersapi.service.UserServiceImpl;
import com.example.usersapi.util.ResponseBuilder;
import com.example.usersapi.validator.UserRequestValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;

public class GetUserHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {

    private static final Logger logger = LoggerFactory.getLogger(GetUserHandler.class);

    private final UserService userService;

    public GetUserHandler() {
        CognitoIdentityProviderClient cognitoClient = CognitoIdentityProviderClient.builder()
                .region(Region.of(System.getenv().getOrDefault("AWS_REGION", "us-east-1")))
                .build();
        this.userService = new UserServiceImpl(new CognitoUserRepository(cognitoClient));
    }

    /** Constructor para pruebas unitarias: permite inyectar un UserService simulado. */
    GetUserHandler(UserService userService) {
        this.userService = userService;
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        String requestId = event.getRequestContext().getRequestId();

        try {
            String userId = event.getPathParameters().get("userId");
            UserRequestValidator.validateUserId(userId);
            User user = userService.getUserById(userId);
            return ResponseBuilder.ok(user, requestId);
        } catch (ValidationException e) {
            return ResponseBuilder.validationError(e.getDetails(), requestId);
        } catch (NotFoundException e) {
            return ResponseBuilder.error(404, "Not Found", e.getMessage(), requestId);
        } catch (Exception e) {
            logger.error("Unexpected error handling getUser request [requestId={}]", requestId, e);
            return ResponseBuilder.error(500, "Internal Server Error", "An unexpected error occurred.", requestId);
        }
    }
}
