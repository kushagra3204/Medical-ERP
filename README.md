# Medical ERP

The goal is to build an **industry-standard ERP** tailored for small and medium-sized pharmacy businesses, with future extensions for healthcare inventory, billing, AI-powered medicine suggestions, and seamless integrations.

---

## 📖 Documentation

- [📌 Proposed Features](./docs/features_proposed.md)  
- [🛠️ Tech Stack](./docs/tech_stack.md)  

---

## 🚀 Getting Started

1. Clone the repository:
   ```bash
   git clone https://github.com/kushagra3204/Medical-ERP.git
   ```

2. Create a new branch for your feature or fix:
   ```bash
   git checkout -b <branch-name(github_username)>
   ```

3. Make your changes in this branch.

4. Commit your changes using the commit message guidelines below.

5. Push the branch to the remote repository:
   ```bash
   git push origin <branch-name(github_username)>
   ```

6. Create a Pull Request (PR) for review and collaboration.

---

## 🤝 Collaboration Guidelines

We follow the **Conventional Commits** specification for commit messages to maintain clarity and consistency.

### Commit Message Format
```
<type>(<scope>): <summary>
```

- **type** → The purpose of the change (see list below).
- **scope** → The module, service, API name, frontend/backend, etc. (optional but recommended).
- **summary** → A short description in the **imperative tone** (e.g., "add feature", "fix bug").

---

### Commit Types

- **feat** → *Feature*: A new feature for the product or project.  
- **fix** → *Fix*: A bug fix.  
- **docs** → *Documentation*: Changes only in documentation.  
- **style** → *Style*: Code style changes (formatting, missing semicolons, etc.) without affecting logic.  
- **refactor** → *Refactor*: Code changes that neither fix a bug nor add a feature (e.g., simplifying code).  
- **test** → *Tests*: Adding or modifying tests without affecting production code.  
- **chore** → *Chore*: Maintenance tasks (e.g., dependency updates, build process).  
- **ci** → *Continuous Integration*: Changes to CI configuration and scripts.  
- **build** → *Build*: Changes that affect the build system or external dependencies.  
- **perf** → *Performance*: Code changes that improve performance.

---

### Examples
- `feat(auth): add login with Google OAuth`
- `fix(api): correct response status code in user service`
- `docs(readme): update setup instructions`
- `style(ui): reformat button component code`
- `refactor(payment): simplify validation logic`
- `test(user): add unit tests for profile update`
- `chore(deps): update React to v19`
- `ci(github-actions): fix build pipeline`
- `build(docker): optimize Dockerfile for smaller image`
- `perf(cache): improve response time by adding Redis`

---

## 🌟 Contribution Workflow

1. Always work on a new branch (`<github_username>`).  
2. Follow the commit style explained above.  
3. Push your branch and create a PR.  
4. Request review from maintainers.  
5. After approval, the PR will be merged.

---

## 📄 License
[MIT License](LICENSE)