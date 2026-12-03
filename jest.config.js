module.exports = {
  testEnvironment: 'jsdom',
  setupFilesAfterEnv: ['<rootDir>/src/test/javascript/jest.setup.js'],
  testMatch: ['**/src/test/javascript/**/*.test.js'],
  collectCoverage: true,
  coverageDirectory: 'target/site/jest-coverage',
  collectCoverageFrom: [
    'src/main/resources/static/theme.js',
    'src/main/resources/static/app.js',
    'src/main/resources/static/js/**/*.js'
  ],
  coverageThreshold: {
    global: {
      branches: 75,
      functions: 90,
      lines: 90,
      statements: 90
    }
  }
};
