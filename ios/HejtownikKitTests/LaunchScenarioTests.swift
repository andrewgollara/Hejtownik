import Testing
@testable import HejtownikKit

struct LaunchScenarioTests {
    @Test func everyNameParsesToItself() {
        for scenario in LaunchScenario.allCases {
            #expect(LaunchScenario.parse(scenario.rawValue) == scenario)
        }
    }

    @Test func absentBlankAndUnknownAreNil() {
        #expect(LaunchScenario.parse(nil) == nil)
        #expect(LaunchScenario.parse("") == nil)
        #expect(LaunchScenario.parse("   ") == nil)
        #expect(LaunchScenario.parse("nope") == nil)
    }

    @Test func whitespaceAroundTheNameIsIgnored() {
        #expect(LaunchScenario.parse(" sampleFeed\n") == .sampleFeed)
    }

    @Test func onlyTheSampleScenariosUseSampleData() {
        #expect(LaunchScenario.sampleFeed.usesSampleData)
        #expect(LaunchScenario.samplePost.usesSampleData)
        #expect(!LaunchScenario.login.usesSampleData)
        #expect(!LaunchScenario.liveFeed.usesSampleData)
        #expect(!LaunchScenario.keychainProbe.usesSampleData)
    }
}
