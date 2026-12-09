package com.switchly.api.service;

import com.switchly.api.dto.*;
import com.switchly.api.exception.ConflictException;
import com.switchly.api.exception.NotFoundException;
import com.switchly.api.exception.UnauthorizedException;
import com.switchly.api.model.Membership;
import com.switchly.api.model.Organization;
import com.switchly.api.model.Project;
import com.switchly.api.model.Role;
import com.switchly.api.model.User;
import com.switchly.api.repository.MembershipRepository;
import com.switchly.api.repository.UserRepository;
import com.switchly.api.security.CurrentUser;
import com.switchly.api.security.TokenService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final OrganizationService organizationService;
    private final ProjectService projectService;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final TokenService tokenService;

    public AuthService(UserRepository userRepository,
                       MembershipRepository membershipRepository,
                       OrganizationService organizationService,
                       ProjectService projectService,
                       TokenService tokenService) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.organizationService = organizationService;
        this.projectService = projectService;
        this.tokenService = tokenService;
    }

    public SignupResponse signup(SignupRequest request) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with email '" + email + "' already exists");
        }

        // 1. The user. We store a hash of the password, never the password itself.
        String passwordHash = passwordEncoder.encode(request.password());
        User user = userRepository.save(new User(UUID.randomUUID(), email, passwordHash, request.name()));

        // 2. Their organization.
        Organization organization = organizationService.create(request.organizationName());

        // 3. The link between them: this user is an admin of this organization.
        membershipRepository.save(new Membership(UUID.randomUUID(), user.getId(), organization.getId(), Role.TENANT_ADMIN));

        // 4. A first project, which also creates dev, staging and prod.
        Project project = projectService.create(organization.getId(), "Default Project");

        String token = tokenService.createToken(user);

        return new SignupResponse(user.getId(), user.getEmail(), user.getName(),
                organization.getId(), organization.getName(), project.getId(), token);
    }

    public LoginResponse login(LoginRequest request) {
        String email = request.email().trim().toLowerCase();

        User user = userRepository.findByEmail(email).orElseThrow(() -> new UnauthorizedException("Invalid email"));
        if(!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid password");
        }

        String token = tokenService.createToken(user);

        return new LoginResponse(token, "Bearer", tokenService.getExpirySeconds());
    }

    public MeResponse me() {
        CurrentUser currentUser = new CurrentUser();
        User user = userRepository.findById(currentUser.id()).orElseThrow(() -> new NotFoundException("User not found"));

        List<Membership> membershipList = membershipRepository.findByUserId(currentUser.id());
        List<MeResponse.MembershipInfo> membershipInfo = new ArrayList<>();
        for(Membership membership : membershipList) {
            Organization organization = organizationService.findById(membership.getOrganizationId());
            membershipInfo.add(new MeResponse.MembershipInfo(membership.getOrganizationId(), organization.getName(), membership.getRole()));
        }
        return new MeResponse(user.getId(), user.getEmail(), user.getName(), user.isPlatformOwner(), membershipInfo);
    }
}