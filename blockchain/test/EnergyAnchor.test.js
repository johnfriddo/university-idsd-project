// Tests of the EnergyAnchor contract on an in-memory Ganache chain, with Mocha, Chai and web3.js as in the slides
// (Solidity2). The Owner and Authorization tests follow the checks the slides list for those patterns.

import { expect } from 'chai';
import ganache from 'ganache';
import { Web3 } from 'web3';
import { compileEnergyAnchor } from '../scripts/compile.js';

const { abi, bytecode } = compileEnergyAnchor();
const ROOT_A = '0x' + 'a1'.repeat(32);
const ROOT_B = '0x' + 'b2'.repeat(32);
const ZERO = '0x' + '00'.repeat(32);

describe('EnergyAnchor', function () {
  let web3;
  let owner;
  let server;
  let stranger;
  let contract;

  beforeEach(async function () {
    web3 = new Web3(ganache.provider({ logging: { quiet: true }, wallet: { deterministic: true } }));
    [owner, server, stranger] = await web3.eth.getAccounts();
    contract = await new web3.eth.Contract(abi).deploy({ data: bytecode }).send({ from: owner, gas: 3_000_000 });
  });

  /**
   * Checks that a transaction is rejected for the given reason. A sent transaction that fails reports only that it
   * was reverted, so the reason is read by simulating the same call first; then the transaction is really sent, to
   * check that it is rejected on the chain too.
   */
  async function expectRevert(method, from, reason) {
    try {
      await method.call({ from });
      expect.fail(`the call should have been rejected with "${reason}"`);
    } catch (error) {
      expect(error.cause?.message ?? error.message).to.include(`revert ${reason}`);
    }
    try {
      await method.send({ from, gas: 500_000 });
    } catch (error) {
      expect(error.name).to.equal('TransactionRevertedWithoutReasonError');
      return;
    }
    expect.fail(`the transaction should have been rejected with "${reason}"`);
  }

  describe('Owner', function () {
    it('makes the deployer the owner', async function () {
      expect(await contract.methods.getOwner().call()).to.equal(owner);
    });

    it('lets the owner hand the contract over to another account', async function () {
      await contract.methods.changeOwner(server).send({ from: owner });

      expect(await contract.methods.getOwner().call()).to.equal(server);
      await expectRevert(contract.methods.changeOwner(owner), owner, 'Not owner!');
    });

    it('rejects owner operations sent by another account', async function () {
      await expectRevert(contract.methods.changeOwner(stranger), stranger, 'Not owner!');
      await expectRevert(contract.methods.setAuthorization(stranger, true), stranger, 'Not owner!');
    });
  });

  describe('Authorization', function () {
    it('authorizes the deployer only', async function () {
      expect(await contract.methods.isAuthorized(owner).call()).to.equal(true);
      expect(await contract.methods.isAuthorized(server).call()).to.equal(false);
    });

    it('lets only the accounts authorized by the owner anchor a day', async function () {
      await expectRevert(contract.methods.anchorDay(20190615, ROOT_A), server, 'Not authorized!');

      await contract.methods.setAuthorization(server, true).send({ from: owner });
      await contract.methods.anchorDay(20190615, ROOT_A).send({ from: server, gas: 200_000 });
      expect((await contract.methods.latestAnchor(20190615).call()).root).to.equal(ROOT_A);

      await contract.methods.setAuthorization(server, false).send({ from: owner });
      await expectRevert(contract.methods.anchorDay(20190616, ROOT_A), server, 'Not authorized!');
    });
  });

  describe('anchoring', function () {
    it('has nothing for a day never anchored', async function () {
      const latest = await contract.methods.latestAnchor(20190615).call();

      expect(latest.root).to.equal(ZERO);
      expect(Number(latest.version)).to.equal(0);
      expect((await contract.methods.history(20190615).call()).roots).to.deep.equal([]);
    });

    it('records the root of a day with the time of the block', async function () {
      const receipt = await contract.methods.anchorDay(20190615, ROOT_A).send({ from: owner, gas: 200_000 });
      const block = await web3.eth.getBlock(receipt.blockNumber);

      const latest = await contract.methods.latestAnchor(20190615).call();
      expect(latest.root).to.equal(ROOT_A);
      expect(Number(latest.version)).to.equal(1);
      expect(latest.anchoredAt).to.equal(block.timestamp);
      const event = receipt.events.DayAnchored.returnValues;
      expect(Number(event.day)).to.equal(20190615);
      expect(Number(event.version)).to.equal(1);
      expect(event.root).to.equal(ROOT_A);
    });

    it('keeps every version of a day, oldest first', async function () {
      await contract.methods.anchorDay(20190615, ROOT_A).send({ from: owner, gas: 200_000 });
      await contract.methods.anchorDay(20190615, ROOT_B).send({ from: owner, gas: 200_000 });
      await contract.methods.anchorDay(20190615, ROOT_A).send({ from: owner, gas: 200_000 }); // an undo

      const latest = await contract.methods.latestAnchor(20190615).call();
      expect(Number(latest.version)).to.equal(3);
      expect((await contract.methods.history(20190615).call()).roots).to.deep.equal([ROOT_A, ROOT_B, ROOT_A]);
    });

    it('does not add a version when the root in force is sent again', async function () {
      await contract.methods.anchorDay(20190615, ROOT_A).send({ from: owner, gas: 200_000 });

      const retry = await contract.methods.anchorDay(20190615, ROOT_A).send({ from: owner, gas: 200_000 });

      expect(retry.events?.DayAnchored).to.equal(undefined);
      expect(Number((await contract.methods.latestAnchor(20190615).call()).version)).to.equal(1);
    });

    it('anchors many days in one transaction', async function () {
      await contract.methods.anchorDays([20190615, 20190616], [ROOT_A, ROOT_B]).send({ from: owner, gas: 500_000 });

      expect((await contract.methods.latestAnchor(20190615).call()).root).to.equal(ROOT_A);
      expect((await contract.methods.latestAnchor(20190616).call()).root).to.equal(ROOT_B);
      await expectRevert(contract.methods.anchorDays([20190617], [ROOT_A, ROOT_B]), owner,
          'Lengths differ');
    });

    it('rejects an empty day or root', async function () {
      await expectRevert(contract.methods.anchorDay(0, ROOT_A), owner, 'Invalid day');
      await expectRevert(contract.methods.anchorDay(20190615, ZERO), owner, 'Invalid root');
    });

    it('reports the gas of the initial anchoring', async function () {
      const days = Array.from({ length: 100 }, (_, i) => 20170101 + i);
      const roots = days.map((day) => web3.utils.padLeft(web3.utils.numberToHex(day), 64));

      const receipt = await contract.methods.anchorDays(days, roots).send({ from: owner, gas: 15_000_000 });

      const perDay = Number(receipt.gasUsed) / days.length;
      console.log(`      gas: ${receipt.gasUsed} for ${days.length} days, about ${Math.round(perDay)} per day`);
      expect(perDay).to.be.below(80_000);
    });
  });
});
